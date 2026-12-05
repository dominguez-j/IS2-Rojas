from dataclasses import replace
from types import SimpleNamespace
from unittest.mock import AsyncMock, call
from uuid import uuid4

import httpx
import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from faststream.rabbit import RabbitBroker, RabbitQueue

from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.inbound.web.websocket import websocket_router
from app.adapter.messaging.notification_contracts import AudienceNotice
from app.adapter.messaging.server_bindings import RabbitServerWatchBindings
from app.adapter.messaging.topology import message_events_exchange, server_routing_key
from app.adapter.outbound.integration.server_channel_access import ServerChannelAccessClient
from app.application.errors import ServerWatchDeniedError, ServerWatchUnavailableError
from app.application.model.notification import ServerAudience, ThumbnailRefreshFrame
from tests.support import (
    FakeChannelAccess,
    FakeChannelBindings,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
)

SERVER = uuid4()
OTHER_SERVER = uuid4()


def set_watch(socket, server_id):
    request_id = str(uuid4())
    socket.send_json(
        {
            "type": "server.watch.set",
            "serverId": str(server_id) if server_id is not None else None,
            "requestId": request_id,
        }
    )
    response = socket.receive_json()
    assert response["requestId"] == request_id
    return response


def test_server_watch_routes_only_to_observers_and_clears_failed_switch() -> None:
    broker = RabbitBroker()
    broker.declare_queue = AsyncMock()
    broker.declare_exchange = AsyncMock()
    queue = RabbitQueue("audience-test")
    exchange = message_events_exchange("messaging.events.v2")
    bindings = RabbitServerWatchBindings(broker, queue, exchange)
    registry = ConnectionRegistry(
        max_subscriptions=10, bindings=FakeChannelBindings(), server_watch_bindings=bindings
    )

    async def authorize(server_id, username):
        assert username in {"mateo", "lucia"}
        if server_id == OTHER_SERVER:
            raise ServerWatchDeniedError("No es miembro")

    access = SimpleNamespace(authorize_server_watch=AsyncMock(side_effect=authorize))
    dependencies = replace(
        messaging_dependencies(FakeMessageRepository(), FakeChannelAccess(channel_access())),
        registry=registry,
        server_watch_access=access,
    )
    app = FastAPI()
    app.include_router(websocket_router(lambda: dependencies))
    consumer = MessageEventConsumer(broker, exchange, queue, lambda: registry)
    notice = AudienceNotice(
        eventId=uuid4(),
        audience=ServerAudience(serverId=SERVER),
        frame=ThumbnailRefreshFrame(username="ana"),
    ).model_dump_json(by_alias=True)
    incoming = SimpleNamespace(
        raw_message=SimpleNamespace(routing_key=server_routing_key(SERVER)),
        message_id=None,
        ack=AsyncMock(),
    )
    with TestClient(app) as client:
        client.portal.call(bindings.start)
        with (
            client.websocket_connect(f"/api/v1/ws?access_token={access_token('mateo')}") as first,
            client.websocket_connect(f"/api/v1/ws?access_token={access_token('lucia')}") as second,
            client.websocket_connect(f"/api/v1/ws?access_token={access_token('ana')}") as outside,
        ):
            for socket in (first, second, outside):
                assert socket.receive_json()["type"] == "ready"
            assert set_watch(first, SERVER)["type"] == "server.watch.set.ack"
            assert set_watch(first, SERVER)["type"] == "server.watch.set.ack"
            assert set_watch(second, SERVER)["type"] == "server.watch.set.ack"
            assert access.authorize_server_watch.await_args_list == [
                call(SERVER, "mateo"),
                call(SERVER, "lucia"),
            ]
            bound_queue = broker.declare_queue.return_value
            bound_queue.bind.assert_awaited_once_with(
                broker.declare_exchange.return_value,
                routing_key=server_routing_key(SERVER),
                robust=True,
            )
            client.portal.call(consumer.process, notice.encode(), incoming)
            expected = {"type": "thumbnail-refresh", "username": "ana"}
            assert first.receive_json() == second.receive_json() == expected
            outside.send_json({"type": "ping"})
            assert outside.receive_json() == {"type": "pong"}

            assert set_watch(first, OTHER_SERVER)["code"] == "forbidden"
            bound_queue.unbind.assert_not_awaited()
            client.portal.call(consumer.process, notice.encode(), incoming)
            assert second.receive_json() == expected
            first.send_json({"type": "ping"})
            assert first.receive_json() == {"type": "pong"}

            assert set_watch(second, None)["serverId"] is None
            bound_queue.unbind.assert_awaited_once_with(
                broker.declare_exchange.return_value, routing_key=server_routing_key(SERVER)
            )
            assert set_watch(second, SERVER)["type"] == "server.watch.set.ack"
        assert bound_queue.unbind.await_count == 2


async def test_binding_failure_can_be_retried() -> None:
    broker = RabbitBroker()
    broker.declare_queue = AsyncMock()
    broker.declare_exchange = AsyncMock()
    queue = broker.declare_queue.return_value
    queue.bind.side_effect = [RuntimeError("broker down"), None]
    bindings = RabbitServerWatchBindings(
        broker, RabbitQueue("test"), message_events_exchange("messaging.events.v2")
    )
    await bindings.start()
    with pytest.raises(ServerWatchUnavailableError):
        await bindings.acquire(SERVER)
    await bindings.acquire(SERVER)
    await bindings.release(SERVER)
    assert queue.bind.await_count == 2
    queue.unbind.assert_awaited_once()


@pytest.mark.parametrize("status", [204, 403, 404, 401, 500])
async def test_server_watch_authorization_uses_internal_endpoint(status: int) -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == f"/internal/servers/{SERVER}/watch-authorization"
        assert request.url.params["username"] == "mateo"
        assert request.headers["authorization"] == "Internal secret"
        return httpx.Response(status)

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as http:
        access = ServerChannelAccessClient(http, base_url="http://server", internal_secret="secret")
        if status == 204:
            await access.authorize_server_watch(SERVER, "mateo")
        else:
            with pytest.raises(Exception) as error:
                await access.authorize_server_watch(SERVER, "mateo")
            assert (
                error.value.code
                == {
                    403: "forbidden",
                    404: "server_not_found",
                    401: "internal_error",
                    500: "internal_error",
                }[status]
            )
