"""Application composition root."""

from asyncio import CancelledError, Task, create_task
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager, suppress
from datetime import timedelta

import httpx
from fastapi import FastAPI
from faststream import FastStream
from faststream.rabbit import Channel, RabbitBroker
from sqlalchemy import select
from sqlalchemy.engine import URL, make_url
from sqlalchemy.ext.asyncio import AsyncEngine, async_sessionmaker, create_async_engine

from app.adapter.inbound.messaging.channel_push import ChannelPushMessaging, ChannelPushRuntime
from app.adapter.inbound.messaging.chat_push import ChatPushConsumer
from app.adapter.inbound.messaging.chat_push_bindings import (
    CHAT_PUSH_EXCHANGE,
    DM_PUSH_QUEUE,
    SERVER_PUSH_QUEUE,
)
from app.adapter.inbound.messaging.expo_receipts import ExpoReceiptMessaging
from app.adapter.inbound.messaging.incoming_call import IncomingCallConsumer
from app.adapter.inbound.messaging.recovery_email import RecoveryEmailConsumer
from app.adapter.inbound.messaging.session_revoked import SessionRevocationConsumer
from app.adapter.inbound.messaging.topology import email_topology, session_revocation_topology
from app.adapter.inbound.web.health import health_routes
from app.adapter.inbound.web.push_installations import push_installation_api
from app.adapter.outbound.integration.expo_push_sender import ExpoPushSender
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.adapter.outbound.integration.simulated_push_sender import SimulatedPushSender
from app.adapter.outbound.integration.smtp_email_sender import SmtpEmailSender
from app.adapter.outbound.integration.web_push_sender import WebPushSender
from app.adapter.outbound.persistence.binding_projection import SqlAlchemyBindingProjection
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.expo_receipts import SqlAlchemyExpoReceiptStore
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.permission_protocol import PermissionProtocolStore
from app.adapter.outbound.persistence.permission_recovery import PostgresPermissionRecovery
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.adapter.outbound.persistence.push_permission_state import SqlAlchemyPushPermissionState
from app.adapter.outbound.persistence.sqlalchemy_delivery_repository import (
    SqlAlchemyDeliveryRepository,
)
from app.application.port.inbound.recovery_email import RecoveryEmailDelivery
from app.application.port.outbound.chat_push import PushSender, PushTransport
from app.application.port.outbound.push_installation_repository import PushProvider
from app.application.retry_policy import RetryPolicy
from app.application.service.chat_push import SendChatPush
from app.application.service.durable_channel_push import DurableChannelPush
from app.application.service.expo_receipt_dispatch import ExpoReceiptDispatcher
from app.application.service.expo_receipts import ExpoReceiptWork
from app.application.service.incoming_call_push import SendIncomingCallPush
from app.application.service.permission_work import PermissionWork
from app.application.service.push_installations import PushInstallations
from app.application.service.send_recovery_email import SendRecoveryEmailService
from app.core.config import Settings
from app.core.logging import configure_logging, get_logger

settings = Settings()
configure_logging(
    settings.log_level,
    service_name=settings.service_name,
    environment=settings.environment,
    version=settings.service_version,
)
log = get_logger(__name__)

broker = RabbitBroker(
    settings.rabbitmq_url.get_secret_value(),
    default_channel=Channel(prefetch_count=4, publisher_confirms=True, on_return_raises=True),
)
app = FastStream(broker)
retry_policy = RetryPolicy()
topology = email_topology(settings, retry_policy)
engine: AsyncEngine | None = None
service: RecoveryEmailDelivery | None = None
push_installations: PushInstallations | None = None
chat_push: SendChatPush | None = None
call_push: SendIncomingCallPush | None = None
expo_client: httpx.AsyncClient | None = None
expo_sender: ExpoPushSender | None = None
expo_receipts: tuple[ExpoReceiptWork, ExpoReceiptDispatcher] | None = None
expo_recovery_task: Task[None] | None = None
permission_work_task: Task[None] | None = None
permission_work: PermissionWork | None = None
channel_runtime: ChannelPushRuntime | None = None
channel_messaging = ChannelPushMessaging(
    broker,
    settings.server_requests_exchange,
    settings.server_events_exchange,
    durable_requests=True,
    versioned=True,
)
expo_messaging = ExpoReceiptMessaging(broker)


def get_channel_runtime() -> ChannelPushRuntime | None:
    return channel_runtime


_LIBPQ_ONLY_QUERY_PARAMS = frozenset(
    {"channel_binding", "sslcert", "sslkey", "sslrootcert", "sslcrl"}
)


def _async_database_url(raw: str) -> URL:
    """Adapt a libpq-style URL to the asyncpg dialect accepted by SQLAlchemy."""
    url = make_url(raw).set(drivername="postgresql+asyncpg")
    raw_query = url.query
    query = {
        key: value
        for key, value in raw_query.items()
        if key not in _LIBPQ_ONLY_QUERY_PARAMS and key != "sslmode"
    }
    sslmode = raw_query.get("sslmode")
    if sslmode is not None:
        query["ssl"] = sslmode
    return url.set(query=query)


async def database_ready() -> bool:
    if engine is None:
        return False
    async with engine.connect() as connection:
        await connection.execute(select(1))
    return True


messaging_asgi = app.as_asgi(health_routes(broker, database_ready))


def get_push_installations() -> PushInstallations | None:
    return push_installations


@asynccontextmanager
async def lifespan(_: FastAPI) -> AsyncIterator[None]:
    async with messaging_asgi.start_lifespan_context():
        yield


def create_push_sender() -> PushSender:
    global expo_client, expo_sender
    transports: dict[PushProvider, PushTransport] = {}
    if settings.push_expo_enabled:
        expo_client = httpx.AsyncClient(
            limits=httpx.Limits(max_connections=settings.expo_push_concurrency)
        )
        expo_sender = ExpoPushSender(
            expo_client,
            access_token=settings.expo_access_token.get_secret_value()
            if settings.expo_access_token is not None
            else None,
            timeout_seconds=settings.expo_push_timeout_seconds,
            concurrency=settings.expo_push_concurrency,
        )
        transports["expo"] = expo_sender
    else:
        expo_sender = None
        transports["expo"] = SimulatedPushSender()
    if settings.push_web_enabled and settings.web_push_vapid_private_key is not None:
        transports["webpush"] = WebPushSender(
            settings.web_push_vapid_private_key.get_secret_value(),
            settings.web_push_vapid_subject,
            timeout_seconds=settings.expo_push_timeout_seconds,
        )
    return RoutingPushSender(transports)


async def close_push_clients() -> None:
    global expo_client, expo_sender
    expo_sender = None
    if expo_client is not None:
        await expo_client.aclose()
        expo_client = None


def get_chat_push() -> SendChatPush | None:
    return chat_push


def get_call_push() -> SendIncomingCallPush | None:
    return call_push


def get_expo_receipts() -> tuple[ExpoReceiptWork, ExpoReceiptDispatcher] | None:
    return expo_receipts


asgi_app = push_installation_api(
    get_push_installations,
    lifespan=lifespan,
    get_chat_push=get_chat_push,
    channel_mutes_enabled=settings.push_channel_simulation_enabled is True,
)
asgi_app.mount("/", messaging_asgi)


def get_service() -> RecoveryEmailDelivery:
    if service is None:
        raise RuntimeError("Notification dependencies are not initialized")
    return service


RecoveryEmailConsumer(broker, topology, get_service, retry_policy).register()
SessionRevocationConsumer(
    broker, session_revocation_topology(settings), get_push_installations
).register()
if settings.push_dm_simulation_enabled:
    ChatPushConsumer(get_chat_push).register(broker, DM_PUSH_QUEUE)
if settings.push_dm_simulation_enabled or settings.push_channel_simulation_enabled:
    channel_messaging.register(get_channel_runtime)
if settings.push_call_enabled:
    IncomingCallConsumer(get_call_push).register(broker, settings.voice_events_exchange)
if settings.push_expo_enabled and (
    settings.push_dm_simulation_enabled
    or settings.push_channel_simulation_enabled
    or settings.push_call_enabled
):
    expo_messaging.register(get_expo_receipts)


def request_binding_reconciliation() -> None:
    if permission_work is not None:
        permission_work.request()


@app.on_startup
async def initialize_dependencies() -> None:
    """Prepare persistence and internal retry queues before consuming messages."""
    global engine, service, push_installations, chat_push, call_push
    global channel_runtime, permission_work, expo_receipts
    database_url = _async_database_url(settings.database_url.get_secret_value())
    if (
        settings.push_dm_simulation_enabled or settings.push_channel_simulation_enabled
    ) and "-pooler" in (database_url.host or ""):
        raise ValueError("Versioned push binding effects require a direct PostgreSQL connection")
    engine = create_async_engine(database_url, hide_parameters=True)
    try:
        await run_migrations(engine, settings.migration_path)
        sessions = async_sessionmaker(engine, expire_on_commit=False)
        deliveries = SqlAlchemyDeliveryRepository(sessions)
        service = SendRecoveryEmailService(deliveries, SmtpEmailSender(settings), retry_policy)
        registrations = SqlAlchemyPushInstallationRepository(sessions)
        push_installations = PushInstallations(
            registrations,
            settings.environment,
            timedelta(days=settings.push_installation_ttl_days),
            bindings_changed=request_binding_reconciliation,
            associations=registrations,
        )
        await broker.connect()
        chat_enabled = (
            settings.push_dm_simulation_enabled or settings.push_channel_simulation_enabled
        )
        if chat_enabled or settings.push_call_enabled:
            chat_store = SqlAlchemyChatPushStore(
                sessions, bindings_changed=request_binding_reconciliation
            )
            sender = create_push_sender()
            receipt_store = None
            dispatch_receipt = None
            if expo_sender is not None:
                receipt_store = SqlAlchemyExpoReceiptStore(
                    sessions, settings.environment, bindings_changed=request_binding_reconciliation
                )
                dispatcher = ExpoReceiptDispatcher(receipt_store, expo_messaging.publish)
                expo_receipts = ExpoReceiptWork(receipt_store, expo_sender), dispatcher
                dispatch_receipt = dispatcher.dispatch
                await expo_messaging.setup()
        if settings.push_call_enabled:
            call_push = SendIncomingCallPush(
                chat_store,
                sender,
                settings.environment,
                receipt_store=receipt_store,
                dispatch_receipt=dispatch_receipt,
            )
        if chat_enabled:
            await broker.declare_exchange(CHAT_PUSH_EXCHANGE)
            await broker.declare_queue(SERVER_PUSH_QUEUE)
            chat_push = SendChatPush(
                chat_store,
                sender,
                settings.environment,
                receipt_store=receipt_store,
                dispatch_receipt=dispatch_receipt,
            )
            protocol = PermissionProtocolStore(sessions, settings.environment)
            durable_state = SqlAlchemyPushPermissionState(
                sessions, settings.environment, protocol=protocol
            )
            await durable_state.mark_reader_snapshots_suspect()
            receiver = DurableChannelPush(durable_state, channel_messaging, chat_push)
            projection = SqlAlchemyBindingProjection(
                engine,
                sessions,
                settings.environment,
                dm_enabled=bool(settings.push_dm_simulation_enabled),
            )
            await projection.bootstrap()
            permission_work = PermissionWork(
                projection,
                protocol,
                receiver.lookup_memberships,
                channel_messaging.apply_binding,
                channel_messaging.publish_result,
                PostgresPermissionRecovery(sessions, settings.environment),
            )
            channel_runtime = ChannelPushRuntime(
                receiver,
                receiver,
                channel_messaging,
                chat_store,
                settings.environment,
                bindings_changed=request_binding_reconciliation,
                protocol=protocol,
                channel_enabled=bool(settings.push_channel_simulation_enabled),
            )
            await channel_messaging.setup()
        for queue in topology.retry_queues.values():
            await broker.declare_queue(queue)
    except Exception:
        await close_channel_state()
        await close_push_clients()
        await engine.dispose()
        engine = None
        service = None
        push_installations = None
        chat_push = None
        raise


@app.after_startup
async def log_startup() -> None:
    """Record successful broker startup without exposing credentials."""
    global permission_work_task, expo_recovery_task
    if permission_work is not None:
        permission_work_task = create_task(permission_work.run())
    if expo_receipts is not None and settings.expo_receipt_recovery_enabled:
        expo_recovery_task = create_task(expo_receipts[1].run_recovery())
    log.info(
        "service.started",
        outcome="success",
    )


@app.on_shutdown
async def stop_chat_bindings() -> None:
    global permission_work_task, expo_recovery_task
    if expo_recovery_task is not None:
        expo_recovery_task.cancel()
        with suppress(CancelledError):
            await expo_recovery_task
        expo_recovery_task = None
    if permission_work_task is not None:
        permission_work_task.cancel()
        with suppress(CancelledError):
            await permission_work_task
        permission_work_task = None


async def close_channel_state() -> None:
    global channel_runtime, permission_work, expo_receipts, call_push
    expo_receipts = None
    call_push = None
    permission_work = None
    channel_runtime = None


@app.after_shutdown
async def log_shutdown() -> None:
    """Record graceful application shutdown."""
    global engine, service, push_installations, chat_push
    await close_channel_state()
    await close_push_clients()
    if engine is not None:
        await engine.dispose()
    engine = None
    service = None
    push_installations = None
    chat_push = None
    log.info("service.stopped", outcome="success")
