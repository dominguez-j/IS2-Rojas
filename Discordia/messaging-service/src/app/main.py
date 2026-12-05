"""Application composition root."""

import asyncio
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager, suppress

import httpx
from fastapi import FastAPI
from faststream.rabbit import Channel, ExchangeType, RabbitBroker, RabbitExchange
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncEngine, async_sessionmaker, create_async_engine

from app.adapter.inbound.messaging.attachment_cleanup import AttachmentCleanupConsumer
from app.adapter.inbound.messaging.attachment_confirmation import AttachmentConfirmationConsumer
from app.adapter.inbound.messaging.attachment_deletion import (
    AttachmentDeletionWorker,
    register_deletion_results,
)
from app.adapter.inbound.messaging.attachment_replay import (
    AttachmentReplayWorker,
    register_replay_closures,
)
from app.adapter.inbound.messaging.authorization_events import (
    AuthorizationEventConsumer,
    ServerAccessRevocationConsumer,
)
from app.adapter.inbound.messaging.channel_events import ChannelEventConsumer
from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.inbound.messaging.notification_subscriptions import NotificationSubscriptions
from app.adapter.inbound.messaging.session_revoked import SessionRevocationConsumer
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.inbound.web.conversations import conversations_router
from app.adapter.inbound.web.dependencies import MessagingDependencies
from app.adapter.inbound.web.health import health_router
from app.adapter.inbound.web.history import history_router
from app.adapter.inbound.web.internal_messages import internal_messages_router
from app.adapter.inbound.web.investigations import investigations_router
from app.adapter.inbound.web.openapi import (
    OPENAPI_DESCRIPTION,
    OPENAPI_TITLE,
    OPENAPI_VERSION,
    configure_openapi,
)
from app.adapter.inbound.web.presence_connections import LocalPresenceConnections
from app.adapter.inbound.web.presence_maintenance import PresenceMaintenance
from app.adapter.inbound.web.problem_details import register_problem_details
from app.adapter.inbound.web.read_states import read_states_router
from app.adapter.inbound.web.search import search_router
from app.adapter.inbound.web.session_revocation_sweeper import SessionRevocationSweeper
from app.adapter.inbound.web.websocket import websocket_router
from app.adapter.messaging.bindings import RabbitChannelEventBindings
from app.adapter.messaging.dm_user_bindings import RabbitDmUserEventBindings
from app.adapter.messaging.notification_registry import build_notification_registry
from app.adapter.messaging.server_bindings import RabbitServerWatchBindings
from app.adapter.messaging.topology import (
    authorization_changed_queue,
    channel_deleted_queue,
    chat_push_exchange,
    instance_event_queue,
    message_events_exchange,
    moderation_events_exchange,
    server_events_exchange,
    session_revoked_exchange,
)
from app.adapter.outbound.integration.bis_message_upload import (
    BisMessageUploadClient,
    GoogleServiceIdentityToken,
)
from app.adapter.outbound.integration.cached_channel_access import CachedChannelAccess
from app.adapter.outbound.integration.server_channel_access import ServerChannelAccessClient
from app.adapter.outbound.integration.user_dm_policy import UserServiceDmPolicyClient
from app.adapter.outbound.integration.user_presence_state import UserServicePresenceStateClient
from app.adapter.outbound.messaging.audience_publisher import RabbitAudiencePublisher
from app.adapter.outbound.messaging.chat_push_publisher import RabbitChatPushPublisher
from app.adapter.outbound.messaging.moderation_audit_publisher import (
    RabbitModerationAuditPublisher,
)
from app.adapter.outbound.messaging.presence_publisher import RabbitPresencePublisher
from app.adapter.outbound.messaging.rabbit_publisher import RabbitMessageEventPublisher
from app.adapter.outbound.messaging.server_membership_requests import (
    RabbitServerMembershipRequestPublisher,
)
from app.adapter.outbound.persistence.attachment_deletion_repository import (
    SqlAttachmentDeletionRepository,
)
from app.adapter.outbound.persistence.attachment_replay_repository import (
    SqlAttachmentReplayRepository,
)
from app.adapter.outbound.persistence.conversation_read_state_repository import (
    SqlAlchemyConversationReadStateRepository,
)
from app.adapter.outbound.persistence.dm_conversation_repository import (
    SqlAlchemyDmConversationRepository,
)
from app.adapter.outbound.persistence.message_repository import SqlAlchemyMessageRepository
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.read_state_repository import SqlAlchemyReadStateRepository
from app.adapter.outbound.persistence.redis_channel_access_cache import (
    RedisChannelAccessCache,
)
from app.adapter.outbound.persistence.redis_presence_store import RedisPresenceStore
from app.adapter.outbound.persistence.session_revocations import RedisSessionRevocationStore
from app.application.port.outbound.message_upload import (
    AttachmentDeletionResults,
    UnlinkedAttachmentClosure,
)
from app.application.service.check_linked_message_upload import CheckLinkedMessageUploadService
from app.application.service.confirm_message_attachment import ConfirmMessageAttachmentService
from app.application.service.delete_channel_message import DeleteChannelMessageService
from app.application.service.delete_direct_message import DeleteDirectMessageService
from app.application.service.edit_channel_message import EditChannelMessageService
from app.application.service.edit_direct_message import EditDirectMessageService
from app.application.service.investigation_activity import InvestigationActivityService
from app.application.service.list_channel_history import ListChannelHistoryService
from app.application.service.list_direct_messages import (
    ListConversationsService,
    ListDirectMessageHistoryService,
    MarkConversationReadService,
)
from app.application.service.notifications.dm_contacts import (
    CombinedFollowup,
    NotifyDmContacts,
)
from app.application.service.notifications.server_membership import (
    RequestServerNotificationAudience,
)
from app.application.service.prepare_message_upload import PrepareMessageUploadService
from app.application.service.presence import PresenceService
from app.application.service.purge_channel_messages import PurgeChannelMessagesService
from app.application.service.read_states import (
    ListReadStatesService,
    ListWatchedChannelsService,
    MarkChannelReadService,
    MarkServerReadService,
)
from app.application.service.search_channel_messages import SearchChannelMessagesService
from app.application.service.search_direct_messages import SearchDirectMessagesService
from app.application.service.send_channel_message import SendChannelMessageService
from app.application.service.send_direct_message import SendDirectMessageService
from app.application.service.subscribe_channel import SubscribeChannelService
from app.application.service.toggle_message_reaction import ToggleMessageReactionService
from app.core.config import settings
from app.core.database import async_database_url
from app.core.logging import configure_logging, get_logger
from app.core.security import AccessTokenVerifier

configure_logging(settings.log_level)
log = get_logger()

engine: AsyncEngine | None = None
http_client: httpx.AsyncClient | None = None
dependencies: MessagingDependencies | None = None
session_revocations: RedisSessionRevocationStore | None = None
channel_access_cache: RedisChannelAccessCache | None = None
presence_store: RedisPresenceStore | None = None

# Exchange direct + cola exclusiva de esta instancia: la cola se bindea a los canales que
# necesitan sus conexiones locales y cada evento se entrega a sus propios sockets.
broker = RabbitBroker(
    settings.rabbitmq_url.get_secret_value(),
    default_channel=Channel(prefetch_count=4, publisher_confirms=True, on_return_raises=True),
)
events_exchange = message_events_exchange(settings.messaging_events_exchange)
events_queue = instance_event_queue("events")
moderation_exchange = moderation_events_exchange(settings.moderation_events_exchange)
channel_events_exchange = server_events_exchange(settings.server_events_exchange)
channel_deleted = channel_deleted_queue(
    settings.channel_deleted_queue, settings.channel_deleted_routing_key
)
authorization_changed = authorization_changed_queue(
    settings.authorization_events_queue, settings.authorization_changed_routing_key
)


async def database_ready() -> bool:
    """Return whether the service can reach its PostgreSQL database."""
    if engine is None:
        return False
    async with engine.connect() as connection:
        await connection.execute(text("SELECT 1"))
    return True


def get_dependencies() -> MessagingDependencies:
    if dependencies is None:
        raise RuntimeError("Messaging dependencies are not initialized")
    return dependencies


MessageEventConsumer(
    broker,
    events_exchange,
    events_queue,
    lambda: get_dependencies().registry,
).register()

ChannelEventConsumer(
    broker,
    channel_events_exchange,
    channel_deleted,
    lambda: get_dependencies().purge_channel_messages,
    lambda: channel_access_cache,
).register()


def get_attachment_closure() -> UnlinkedAttachmentClosure:
    closure = get_dependencies().attachment_closure
    if closure is None:
        raise RuntimeError("Attachment cleanup is unavailable")
    return closure


if settings.bis_message_attachment_cleanup_enabled:
    AttachmentCleanupConsumer(broker, get_attachment_closure).register()


def get_attachment_confirmation() -> ConfirmMessageAttachmentService:
    service = get_dependencies().confirm_message_attachment
    if service is None:
        raise RuntimeError("Attachment confirmation is unavailable")
    return service


if settings.bis_message_attachment_confirmation_enabled:
    AttachmentConfirmationConsumer(broker, get_attachment_confirmation).register()


def get_attachment_replays() -> SqlAttachmentReplayRepository:
    repository = get_dependencies().attachment_replays
    if repository is None:
        raise RuntimeError("Attachment replay is unavailable")
    return repository


if (
    settings.bis_message_attachment_confirmation_enabled
    and settings.bis_message_attachment_replay_enabled
):
    register_replay_closures(broker, get_attachment_replays)


def get_attachment_deletion_results() -> AttachmentDeletionResults:
    results = get_dependencies().attachment_deletion_results
    if results is None:
        raise RuntimeError("Attachment deletion results are unavailable")
    return results


if settings.bis_linked_attachment_deletion_enabled:
    register_deletion_results(broker, get_attachment_deletion_results)

if settings.channel_access_cache_enabled:
    AuthorizationEventConsumer(
        broker,
        channel_events_exchange,
        authorization_changed,
        lambda: channel_access_cache,
    ).register()

# A diferencia de la invalidación de caché (una cola compartida alcanza, Redis es uno), cortar los
# sockets de quien perdió la membresía tiene que pasar en todas las réplicas.
ServerAccessRevocationConsumer(
    broker,
    channel_events_exchange,
    instance_event_queue("server-access", settings.authorization_changed_routing_key),
    lambda: get_dependencies().registry,
).register()

session_revoked_events_exchange = session_revoked_exchange(settings.session_revoked_exchange)
SessionRevocationConsumer(
    broker,
    session_revoked_events_exchange,
    instance_event_queue("session-revoked"),
    lambda: get_dependencies().registry,
).register()

server_membership_requests = RabbitServerMembershipRequestPublisher(
    broker,
    RabbitExchange(settings.server_requests_exchange, type=ExchangeType.TOPIC, durable=True),
)
audience_publisher = RabbitAudiencePublisher(broker, events_exchange)
dm_contacts_followup = NotifyDmContacts(
    lambda: dependencies.dm_contacts if dependencies is not None else None,
    audience_publisher,
)
notification_registry = build_notification_registry(
    server_membership_requests,
    lambda: dependencies.presence if dependencies is not None else None,
    dm_contacts_followup,
)
notification_subscriptions = NotificationSubscriptions(
    broker,
    NotificationConsumer(notification_registry, audience_publisher),
    notification_registry.select_groups(
        settings.event_handling_groups if settings.segmented_event_handling else None
    ),
    {
        "users": RabbitExchange(
            settings.user_events_exchange, type=ExchangeType.TOPIC, durable=True
        ),
        "server": channel_events_exchange,
        "voice": RabbitExchange(
            settings.voice_events_exchange, type=ExchangeType.TOPIC, durable=True
        ),
    },
)
notification_subscriptions.register()


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncIterator[None]:
    """Prepare persistence and dependencies before serving and release them on shutdown."""
    global engine, http_client, dependencies, session_revocations, channel_access_cache
    global presence_store
    sweeper_task: asyncio.Task[None] | None = None
    presence_task: asyncio.Task[None] | None = None
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    http_client = httpx.AsyncClient(timeout=settings.channel_access_timeout_seconds)
    session_revocations = RedisSessionRevocationStore(settings.redis_url.get_secret_value())
    channel_access_cache = None
    if settings.channel_access_cache_enabled:
        configured_cache_url = settings.channel_access_cache_redis_url
        cache_url = (
            configured_cache_url.get_secret_value()
            if configured_cache_url is not None and configured_cache_url.get_secret_value().strip()
            else settings.redis_url.get_secret_value()
        )
        channel_access_cache = RedisChannelAccessCache.from_url(
            cache_url,
            key_prefix=settings.channel_access_cache_key_prefix,
            revision_ttl_seconds=settings.channel_access_cache_revision_ttl_seconds,
        )
    try:
        await run_migrations(engine, settings.migration_path)
        sessions = async_sessionmaker(engine, expire_on_commit=False)
        channel_bindings = RabbitChannelEventBindings(broker, events_exchange, events_queue)
        dm_user_bindings = RabbitDmUserEventBindings(broker, events_exchange, events_queue)
        server_watch_bindings = RabbitServerWatchBindings(broker, events_queue, events_exchange)
        registry = ConnectionRegistry(
            max_subscriptions=settings.max_subscriptions_per_connection,
            bindings=channel_bindings,
            server_watch_bindings=server_watch_bindings,
        )
        deletion_repository = SqlAttachmentDeletionRepository(sessions)
        deletion_worker = (
            AttachmentDeletionWorker(
                broker,
                deletion_repository,
                replay_enabled=settings.bis_message_attachment_replay_enabled,
            )
            if settings.bis_linked_attachment_deletion_enabled
            else None
        )
        replay_repository = (
            SqlAttachmentReplayRepository(sessions)
            if settings.bis_message_attachment_replay_enabled
            and (
                settings.bis_message_attachment_confirmation_enabled or deletion_worker is not None
            )
            else None
        )
        repository = SqlAlchemyMessageRepository(
            sessions, attachment_deletion_enabled=deletion_worker is not None
        )
        dm_conversations = SqlAlchemyDmConversationRepository(sessions)
        conversation_read_states = SqlAlchemyConversationReadStateRepository(sessions)
        read_states = SqlAlchemyReadStateRepository(sessions)
        server_channel_access = ServerChannelAccessClient(
            http_client,
            base_url=settings.server_service_uri,
            internal_secret=settings.internal_service_secret.get_secret_value(),
        )
        channel_access = server_channel_access
        if channel_access_cache is not None:
            channel_access = CachedChannelAccess(
                server_channel_access,
                channel_access_cache,
                ttl_seconds=settings.channel_access_cache_ttl_seconds,
                stale_if_error_seconds=settings.channel_access_cache_stale_if_error_seconds,
            )
        dm_policy = UserServiceDmPolicyClient(
            http_client,
            base_url=settings.user_service_uri,
            internal_secret=settings.internal_service_secret.get_secret_value(),
        )
        publisher = RabbitMessageEventPublisher(broker, events_exchange)
        chat_push = (
            RabbitChatPushPublisher(broker, chat_push_exchange())
            if settings.chat_push_events_enabled
            else None
        )
        moderation_audit = RabbitModerationAuditPublisher(broker, moderation_exchange)
        upload_client = (
            BisMessageUploadClient(
                http_client,
                settings.bis_message_upload_uri,
                GoogleServiceIdentityToken(
                    http_client, settings.bis_message_upload_uri.rstrip("/")
                ),
            )
            if settings.bis_message_upload_uri
            else None
        )
        presence_connections = LocalPresenceConnections()
        presence = None
        if settings.presence_enabled:
            presence_store = RedisPresenceStore.from_url(
                settings.redis_url.get_secret_value(), key_prefix=settings.presence_key_prefix
            )
            presence = PresenceService(
                presence_store,
                UserServicePresenceStateClient(
                    http_client,
                    base_url=settings.user_service_uri,
                    internal_secret=settings.internal_service_secret.get_secret_value(),
                ),
                RabbitPresencePublisher(
                    audience_publisher,
                    CombinedFollowup(
                        [
                            RequestServerNotificationAudience(server_membership_requests),
                            dm_contacts_followup,
                        ]
                    ),
                ),
                connection_ttl_seconds=settings.presence_connection_ttl_seconds,
                offline_grace_seconds=settings.presence_offline_grace_seconds,
            )
        dependencies = MessagingDependencies(
            presence=presence,
            presence_connections=presence_connections,
            dm_contacts=dm_conversations,
            registry=registry,
            channel_attachment_links=repository if settings.bis_message_download_enabled else None,
            direct_attachment_access=repository if settings.bis_message_download_enabled else None,
            confirm_message_attachment=ConfirmMessageAttachmentService(repository)
            if settings.bis_message_attachment_confirmation_enabled
            else None,
            attachment_replays=replay_repository,
            attachment_deletion_results=deletion_repository
            if deletion_worker is not None
            else None,
            attachment_closure=repository
            if settings.bis_message_attachment_cleanup_enabled
            else None,
            prepare_message_upload=(
                PrepareMessageUploadService(
                    server_channel_access,
                    dm_policy,
                    upload_client,
                    repository,
                )
                if upload_client is not None
                else None
            ),
            check_linked_message_upload=(
                CheckLinkedMessageUploadService(
                    repository, server_channel_access, dm_conversations, upload_client
                )
                if upload_client is not None
                else None
            ),
            send_channel_message=SendChannelMessageService(
                repository,
                channel_access,
                server_channel_access,
                publisher,
                attachment_channel_access=server_channel_access,
                max_length=settings.max_message_length,
                chat_push=chat_push,
            ),
            edit_channel_message=EditChannelMessageService(
                repository,
                channel_access,
                server_channel_access,
                publisher,
                max_length=settings.max_message_length,
            ),
            delete_channel_message=DeleteChannelMessageService(
                repository,
                channel_access,
                publisher,
                moderation_audit,
                attachment_deletions=deletion_worker,
            ),
            subscribe_channel=SubscribeChannelService(
                channel_access,
                repository,
                resync_limit=settings.resync_limit,
            ),
            list_channel_history=ListChannelHistoryService(
                repository,
                channel_access,
                default_limit=settings.history_default_limit,
                max_limit=settings.history_max_limit,
            ),
            search_channel_messages=SearchChannelMessagesService(
                repository,
                channel_access,
                default_limit=settings.search_default_limit,
                max_limit=settings.search_max_limit,
            ),
            list_read_states=ListReadStatesService(channel_access, repository, read_states),
            mark_channel_read=MarkChannelReadService(channel_access, repository, read_states),
            mark_server_read=MarkServerReadService(channel_access, repository, read_states),
            list_watched_channels=ListWatchedChannelsService(channel_access),
            purge_channel_messages=PurgeChannelMessagesService(repository),
            dm_user_bindings=dm_user_bindings,
            send_direct_message=SendDirectMessageService(
                repository,
                dm_conversations,
                dm_policy,
                publisher,
                max_length=settings.max_message_length,
                chat_push=chat_push,
            ),
            edit_direct_message=EditDirectMessageService(
                repository,
                dm_conversations,
                publisher,
                max_length=settings.max_message_length,
            ),
            delete_direct_message=DeleteDirectMessageService(
                repository,
                dm_conversations,
                publisher,
                attachment_deletions=deletion_worker,
            ),
            list_conversations=ListConversationsService(
                dm_conversations,
                repository,
                conversation_read_states,
            ),
            list_direct_message_history=ListDirectMessageHistoryService(
                dm_conversations,
                repository,
                default_limit=settings.history_default_limit,
                max_limit=settings.history_max_limit,
            ),
            search_direct_messages=SearchDirectMessagesService(
                repository,
                dm_conversations,
                default_limit=settings.search_default_limit,
                max_limit=settings.search_max_limit,
            ),
            mark_conversation_read=MarkConversationReadService(
                dm_conversations,
                repository,
                conversation_read_states,
            ),
            toggle_message_reaction=ToggleMessageReactionService(
                repository,
                channel_access,
                publisher,
            ),
            token_verifier=AccessTokenVerifier(
                settings.discordia_jwt_secret.get_secret_value(),
                settings.jwt_issuer,
                session_revocations,
            ),
            server_watch_access=server_channel_access,
            investigation_activity=InvestigationActivityService(repository),
        )
        await notification_subscriptions.bind()
        await broker.start()
        await channel_bindings.start()
        await dm_user_bindings.start()
        await server_watch_bindings.start()
        sweeper_task = asyncio.create_task(
            SessionRevocationSweeper(
                registry,
                session_revocations,
                settings.session_revocation_fallback_seconds,
            ).run()
        )
        if presence is not None:
            presence_task = asyncio.create_task(
                PresenceMaintenance(
                    presence,
                    presence_connections,
                    refresh_seconds=settings.presence_refresh_seconds,
                    sweep_seconds=settings.presence_sweep_seconds,
                ).run()
            )
    except Exception:
        if presence_task is not None:
            presence_task.cancel()
            with suppress(asyncio.CancelledError):
                await presence_task
            presence_task = None
        if presence_store is not None:
            with suppress(Exception):
                await presence_store.close()
            presence_store = None
        if sweeper_task is not None:
            sweeper_task.cancel()
            with suppress(asyncio.CancelledError):
                await sweeper_task
            sweeper_task = None
        dependencies = None
        with suppress(Exception):
            await broker.stop()
        await http_client.aclose()
        http_client = None
        await session_revocations.close()
        session_revocations = None
        if channel_access_cache is not None:
            with suppress(Exception):
                await channel_access_cache.close()
            channel_access_cache = None
        await engine.dispose()
        engine = None
        raise

    log.info(
        "service_started",
        service=settings.service_name,
        environment=settings.environment,
    )
    recovery = (
        asyncio.create_task(deletion_worker.recover_weekly())
        if deletion_worker is not None
        else None
    )
    replay = (
        asyncio.create_task(
            AttachmentReplayWorker(
                broker,
                replay_repository,
                deletion_worker,
                confirmations_enabled=settings.bis_message_attachment_confirmation_enabled,
            ).recover()
        )
        if replay_repository is not None
        else None
    )
    try:
        yield
    finally:
        if replay is not None:
            replay.cancel()
            with suppress(asyncio.CancelledError):
                await replay
        if recovery is not None:
            recovery.cancel()
            with suppress(asyncio.CancelledError):
                await recovery
        if deletion_worker is not None:
            await deletion_worker.close()
        # Primero deja de consumir y publicar; después libera HTTP y base de datos.
        if presence_task is not None:
            presence_task.cancel()
            with suppress(asyncio.CancelledError):
                await presence_task
            presence_task = None
        if sweeper_task is not None:
            sweeper_task.cancel()
            with suppress(asyncio.CancelledError):
                await sweeper_task
            sweeper_task = None
        with suppress(Exception):
            await broker.stop()
        dependencies = None
        if http_client is not None:
            await http_client.aclose()
            http_client = None
        if session_revocations is not None:
            await session_revocations.close()
            session_revocations = None
        if channel_access_cache is not None:
            with suppress(Exception):
                await channel_access_cache.close()
            channel_access_cache = None
        if presence_store is not None:
            with suppress(Exception):
                await presence_store.close()
            presence_store = None
        if engine is not None:
            await engine.dispose()
        engine = None
        log.info("service_stopped", service=settings.service_name)


app = FastAPI(
    title=OPENAPI_TITLE,
    version=OPENAPI_VERSION,
    description=OPENAPI_DESCRIPTION,
    lifespan=lifespan,
)
register_problem_details(app)
app.include_router(health_router(database_ready))
app.include_router(history_router(get_dependencies))
app.include_router(search_router(get_dependencies))
app.include_router(conversations_router(get_dependencies))
app.include_router(read_states_router(get_dependencies))
app.include_router(websocket_router(get_dependencies))
app.include_router(internal_messages_router(get_dependencies))
app.include_router(investigations_router(get_dependencies))
configure_openapi(app)
