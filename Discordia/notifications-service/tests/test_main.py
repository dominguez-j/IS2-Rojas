import json
from asyncio import Event
from contextlib import asynccontextmanager
from unittest.mock import AsyncMock, MagicMock
from uuid import uuid4

import httpx
import pytest
from faststream import FastStream
from faststream.asgi import AsgiFastStream
from faststream.rabbit import RabbitBroker
from httpx import ASGITransport, AsyncClient

from app import main
from app.adapter.inbound.web.health import health_routes
from app.adapter.outbound.integration import web_push_sender
from app.adapter.outbound.integration.expo_push_sender import ExpoPushSender
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.adapter.outbound.integration.simulated_push_sender import SimulatedPushSender
from app.application.model.chat_push import ChannelMessagePush, DirectMessagePush
from app.application.service.send_recovery_email import SendRecoveryEmailService
from app.core.config import Settings


def test_composition_root_builds_faststream_application() -> None:
    assert isinstance(main.app, FastStream)
    assert isinstance(main.messaging_asgi, AsgiFastStream)
    assert isinstance(main.broker, RabbitBroker)
    assert len(health_routes(main.broker)) == 2


def test_async_database_url_translates_sslmode_for_asyncpg() -> None:
    url = main._async_database_url(
        "postgresql://user:secret@ep.example.neon.tech/db?sslmode=require&channel_binding=require"
    )
    assert url.drivername == "postgresql+asyncpg"
    assert url.query.get("ssl") == "require"
    assert "sslmode" not in url.query
    assert "channel_binding" not in url.query


def test_async_database_url_drops_libpq_only_query_parameters() -> None:
    url = main._async_database_url(
        "postgresql://user:secret@ep.example.neon.tech/db"
        "?sslmode=require&sslcert=/certs/client.crt&sslkey=/certs/client.key"
        "&sslrootcert=/certs/root.crt"
    )
    assert url.query.get("ssl") == "require"
    assert not {"sslcert", "sslkey", "sslrootcert"} & set(url.query)


def test_async_database_url_preserves_other_query_parameters() -> None:
    url = main._async_database_url(
        "postgresql://user:secret@localhost:5432/db?application_name=notifications"
    )
    assert url.drivername == "postgresql+asyncpg"
    assert url.query.get("application_name") == "notifications"
    assert "ssl" not in url.query


@pytest.mark.asyncio
async def test_lifecycle_logging_hooks(monkeypatch: pytest.MonkeyPatch) -> None:
    fake_engine = AsyncMock()
    fake_deliveries = AsyncMock()
    monkeypatch.setattr(main, "create_async_engine", lambda _url, **_kwargs: fake_engine)
    monkeypatch.setattr(main, "run_migrations", AsyncMock())
    monkeypatch.setattr(main, "async_sessionmaker", lambda *_args, **_kwargs: object())
    monkeypatch.setattr(main, "SqlAlchemyDeliveryRepository", lambda _sessions: fake_deliveries)
    monkeypatch.setattr(main.broker, "connect", AsyncMock())
    monkeypatch.setattr(main.broker, "declare_queue", AsyncMock())

    await main.initialize_dependencies()
    assert isinstance(main.get_service(), SendRecoveryEmailService)
    await main.log_startup()
    await main.log_shutdown()

    with pytest.raises(RuntimeError, match="not initialized"):
        main.get_service()

    main.run_migrations.assert_awaited_once_with(fake_engine, main.settings.migration_path)
    assert main.broker.declare_queue.await_count == len(main.topology.retry_queues)
    fake_engine.dispose.assert_awaited_once()


async def test_health_routes_stay_mounted_with_installation_api(monkeypatch) -> None:
    connection = AsyncMock()
    engine = MagicMock()
    engine.connect.return_value.__aenter__.return_value = connection
    monkeypatch.setattr(main, "engine", engine)
    monkeypatch.setattr(main.broker, "ping", AsyncMock(return_value=True))

    async with AsyncClient(
        transport=ASGITransport(app=main.asgi_app), base_url="http://ns"
    ) as client:
        assert (await client.get("/internal/livez")).status_code == 204
        assert (await client.get("/internal/readyz")).status_code == 204
        connection.execute.side_effect = TimeoutError
        assert (await client.get("/internal/readyz")).status_code == 503
        assert (await client.get("/internal/livez")).status_code == 204
        connection.execute.side_effect = None
        assert (await client.get("/internal/readyz")).status_code == 204
        schema = (await client.get("/openapi.json")).json()
        assert "/api/v1/notifications/installations/{installation_id}" in schema["paths"]
        operation = schema["paths"]["/api/v1/notifications/installations/{installation_id}"]["put"]
        assert operation["security"] == [{"HTTPBearer": []}]
        assert schema["components"]["securitySchemes"]["HTTPBearer"]["scheme"] == "bearer"


async def test_http_lifespan_preserves_worker_startup_and_shutdown(monkeypatch) -> None:
    events = []

    @asynccontextmanager
    async def worker_lifespan():
        events.append("started")
        try:
            yield
        finally:
            events.append("stopped")

    monkeypatch.setattr(main.messaging_asgi, "start_lifespan_context", worker_lifespan)

    async with main.asgi_app.router.lifespan_context(main.asgi_app):
        assert events == ["started"]

    assert events == ["started", "stopped"]


async def test_expo_client_follows_feature_flag_and_closes(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setattr(main, "settings", Settings(_env_file=None, push_expo_enabled=False))
    sender = main.create_push_sender()
    assert isinstance(sender, RoutingPushSender)
    assert isinstance(sender._transports["expo"], SimulatedPushSender)
    assert main.expo_client is None
    assert main.expo_sender is None

    monkeypatch.setattr(
        main,
        "settings",
        Settings(_env_file=None, push_expo_enabled=True),
    )
    try:
        sender = main.create_push_sender()
        assert isinstance(sender, RoutingPushSender)
        assert isinstance(sender._transports["expo"], ExpoPushSender)
        assert main.expo_sender is sender._transports["expo"]
        client = main.expo_client
        assert client is not None and not client.is_closed
    finally:
        await main.close_push_clients()
    assert client.is_closed and main.expo_client is None
    assert main.expo_sender is None


@pytest.mark.parametrize("scope", ["dm", "channel"])
@pytest.mark.parametrize(
    ("content", "body"),
    [
        ("🙂" * 40, "🙂" * 40),
        ("", "Tenés un mensaje nuevo."),
        (" \n ", "Tenés un mensaje nuevo."),
    ],
)
async def test_configured_push_senders_use_preview_in_body_only(
    monkeypatch: pytest.MonkeyPatch, scope: str, content: str, body: str, vapid_raw_key: str
) -> None:
    monkeypatch.setattr(
        main,
        "settings",
        Settings(
            _env_file=None,
            push_expo_enabled=True,
            push_web_enabled=True,
            web_push_vapid_private_key=vapid_raw_key,
        ),
    )
    message_id, target_id = uuid4(), uuid4()
    navigation = {"version": 1, "messageId": str(message_id), "scope": scope}
    if scope == "dm":
        event = DirectMessagePush(message_id, target_id, "ana", "bruno", content)
        navigation["conversationId"] = str(target_id)
    else:
        server_id = uuid4()
        event = ChannelMessagePush(message_id, server_id, target_id, "ana", content)
        navigation.update(serverId=str(server_id), channelId=str(target_id))
    navigation["notificationGroup"] = (
        f"dm:{target_id}" if scope == "dm" else f"channel:{server_id}:{target_id}"
    )

    def expo_response(request: httpx.Request) -> httpx.Response:
        payload = json.loads(request.content)
        assert payload["body"] == body
        assert payload["data"] == navigation
        return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket"}})

    client = AsyncClient(transport=httpx.MockTransport(expo_response))
    monkeypatch.setattr(main.httpx, "AsyncClient", lambda **_options: client)
    web_send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", web_send)

    try:
        sender = main.create_push_sender()
        await sender.send("expo", "ExpoPushToken[synthetic]", event)
        await sender.send("webpush", '{"endpoint":"https://fcm.googleapis.com/synthetic"}', event)
    finally:
        await main.close_push_clients()

    web_send.assert_awaited_once()
    web_payload = json.loads(web_send.await_args.kwargs["data"])
    assert web_payload["body"] == body
    assert web_payload["data"] == navigation


@pytest.fixture
def push_runtime(monkeypatch):
    engine, state, projection, worker = AsyncMock(), AsyncMock(), AsyncMock(), MagicMock()
    monkeypatch.setattr(main, "create_async_engine", lambda *_args, **_kwargs: engine)
    monkeypatch.setattr(main, "run_migrations", AsyncMock())
    monkeypatch.setattr(main, "async_sessionmaker", lambda *_args, **_kwargs: object())
    monkeypatch.setattr(main, "SqlAlchemyPushPermissionState", lambda *_a, **_kw: state)
    monkeypatch.setattr(main, "SqlAlchemyBindingProjection", lambda *_a, **_kw: projection)
    monkeypatch.setattr(main, "PermissionWork", lambda *_a, **_kw: worker)
    monkeypatch.setattr(main, "create_push_sender", MagicMock())
    for method in ("connect", "declare_queue", "declare_exchange"):
        monkeypatch.setattr(main.broker, method, AsyncMock())
    monkeypatch.setattr(main.channel_messaging, "setup", AsyncMock())
    return engine, state, projection, worker


@pytest.mark.parametrize("dm,channel", [(True, False), (False, True), (True, True)])
async def test_push_startup_has_one_worker_and_shutdown_joins_it(
    monkeypatch, push_runtime, dm, channel
):
    engine, state, projection, worker = push_runtime
    monkeypatch.setattr(
        main,
        "settings",
        Settings(
            _env_file=None, push_dm_simulation_enabled=dm, push_channel_simulation_enabled=channel
        ),
    )
    started, stopped = Event(), Event()

    async def run():
        started.set()
        try:
            await Event().wait()
        finally:
            stopped.set()

    worker.run = AsyncMock(side_effect=run)
    try:
        await main.initialize_dependencies()
        assert isinstance(main.get_service(), SendRecoveryEmailService)
        assert main.channel_runtime.channel_enabled is channel
        state.mark_reader_snapshots_suspect.assert_awaited_once()
        projection.bootstrap.assert_awaited_once()
        await main.log_startup()
        await started.wait()
        main.request_binding_reconciliation()
        worker.request.assert_called_once()
        await main.stop_chat_bindings()
        assert stopped.is_set()
        assert main.permission_work_task is None
    finally:
        await main.stop_chat_bindings()
        await main.log_shutdown()
    engine.dispose.assert_awaited_once()
    assert main.channel_runtime is None
    assert main.permission_work is None


async def test_push_bootstrap_failure_closes_resources_before_retry(monkeypatch, push_runtime):
    engine, _, projection, worker = push_runtime
    monkeypatch.setattr(
        main, "settings", Settings(_env_file=None, push_channel_simulation_enabled=True)
    )
    projection.bootstrap.side_effect = RuntimeError("bootstrap interrupted")
    close_clients = AsyncMock()
    monkeypatch.setattr(main, "close_push_clients", close_clients)
    with pytest.raises(RuntimeError, match="bootstrap interrupted"):
        await main.initialize_dependencies()
    engine.dispose.assert_awaited_once()
    close_clients.assert_awaited_once()
    worker.run.assert_not_called()
    assert main.engine is None and main.chat_push is None and main.permission_work is None


async def test_call_push_can_start_independently_of_chat(monkeypatch, push_runtime):
    monkeypatch.setattr(
        main,
        "settings",
        Settings(_env_file=None, push_call_enabled=True, push_expo_enabled=False),
    )
    try:
        await main.initialize_dependencies()
        assert main.get_call_push() is not None
        assert main.get_chat_push() is None
        assert main.permission_work is None
    finally:
        await main.log_shutdown()
    assert main.get_call_push() is None


@pytest.mark.parametrize("recovery_enabled", [True, False])
async def test_expo_consumer_setup_and_recovery_follow_lifecycle(
    monkeypatch, push_runtime, recovery_enabled
):
    _, _, _, worker = push_runtime
    worker.run = AsyncMock()
    monkeypatch.setattr(
        main,
        "settings",
        Settings(
            _env_file=None,
            push_channel_simulation_enabled=True,
            expo_receipt_recovery_enabled=recovery_enabled,
        ),
    )
    sender = MagicMock(spec=ExpoPushSender)
    monkeypatch.setattr(main, "expo_sender", sender)
    setup = AsyncMock()
    monkeypatch.setattr(main.expo_messaging, "setup", setup)
    started, stopped = Event(), Event()

    async def recovery():
        started.set()
        try:
            await Event().wait()
        finally:
            stopped.set()

    try:
        await main.initialize_dependencies()
        setup.assert_awaited_once()
        work, dispatcher = main.get_expo_receipts()
        assert work._reader is sender
        monkeypatch.setattr(dispatcher, "run_recovery", recovery)
        await main.log_startup()
        if recovery_enabled:
            await started.wait()
        await main.stop_chat_bindings()
        assert stopped.is_set() is recovery_enabled
        assert main.expo_recovery_task is None
    finally:
        await main.stop_chat_bindings()
        await main.log_shutdown()
    assert main.get_expo_receipts() is None


async def test_push_requires_direct_database_before_opening_connections(monkeypatch):
    monkeypatch.setattr(
        main,
        "settings",
        Settings(
            _env_file=None,
            push_dm_simulation_enabled=True,
            database_url="postgresql://test:local@db-pooler.test/ns",
        ),
    )
    create_engine = MagicMock()
    monkeypatch.setattr(main, "create_async_engine", create_engine)
    with pytest.raises(ValueError, match="direct PostgreSQL"):
        await main.initialize_dependencies()
    create_engine.assert_not_called()
