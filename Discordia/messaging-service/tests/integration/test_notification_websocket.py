import asyncio
import json
from datetime import UTC, datetime, timedelta
from urllib.parse import urlencode
from uuid import uuid4

import httpx
import pytest
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from jose import jwt
from websockets.asyncio.client import ClientConnection, connect

from app.core.config import Settings


def websocket_url(base: str, username: str, settings: Settings) -> str:
    token = jwt.encode(
        {
            "sub": username,
            "iss": settings.jwt_issuer,
            "sid": str(uuid4()),
            "exp": datetime.now(UTC) + timedelta(minutes=2),
        },
        settings.discordia_jwt_secret.get_secret_value(),
        algorithm="HS256",
    )
    return f"{base}?{urlencode({'access_token': token})}"


@pytest.mark.parametrize("send_invalid_first", [False, True], ids=["owner-only", "after-invalid"])
async def test_thumbnail_event_reaches_only_its_owner_over_websocket(
    notification_endpoints: tuple[str, str], send_invalid_first: bool
) -> None:
    ws_url, amqp_url = notification_endpoints
    settings = Settings(_env_file=None)
    owner = f"owner-{uuid4().hex[:12]}"
    other = f"other-{uuid4().hex[:12]}"
    async with (
        connect(websocket_url(ws_url, owner, settings)) as owner_socket,
        connect(websocket_url(ws_url, owner, settings)) as second_owner_socket,
        connect(websocket_url(ws_url, other, settings)) as other_socket,
        RabbitBroker(amqp_url) as broker,
    ):
        for socket in (owner_socket, second_owner_socket, other_socket):
            assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5))["type"] == "ready"

        exchange = RabbitExchange(
            settings.user_events_exchange, type=ExchangeType.TOPIC, durable=True
        )
        routing_key = "users.profile.thumbnail-updated.v1"
        event = {
            "eventId": str(uuid4()),
            "source": "users",
            "type": "thumbnail-updated",
            "version": 1,
            "payload": {"username": owner},
        }
        if send_invalid_first:
            invalid_event = {**event, "eventId": str(uuid4()), "version": 2}
            await broker.publish(invalid_event, exchange=exchange, routing_key=routing_key)
            with pytest.raises(TimeoutError):
                await asyncio.wait_for(owner_socket.recv(), timeout=0.5)
        await broker.publish(event, exchange=exchange, routing_key=routing_key)

        expected = {"type": "thumbnail-refresh", "username": owner}
        for socket in (owner_socket, second_owner_socket):
            assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5)) == expected
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(other_socket.recv(), timeout=0.5)


async def set_server_watch(socket: ClientConnection, server_id: str | None) -> dict[str, object]:
    request_id = str(uuid4())
    await socket.send(
        json.dumps({"type": "server.watch.set", "serverId": server_id, "requestId": request_id})
    )
    response = json.loads(await asyncio.wait_for(socket.recv(), timeout=5))
    assert response["requestId"] == request_id
    return response


async def test_server_notice_reaches_only_the_authorized_observer(
    server_watch_endpoints: tuple[str, str, str],
) -> None:
    ws_url, amqp_url, management_url = server_watch_endpoints
    settings = Settings(_env_file=None)
    server_id = str(uuid4())
    routing_key = f"server.{server_id}"
    exchange = RabbitExchange(
        settings.messaging_events_exchange, type=ExchangeType.DIRECT, durable=True
    )
    frame = {"type": "thumbnail-refresh", "username": "mateo"}
    notice = {
        "type": "audience.notification",
        "eventId": str(uuid4()),
        "audience": {"type": "server", "serverId": server_id},
        "frame": frame,
    }

    async with (
        connect(websocket_url(ws_url, "observer", settings)) as observer,
        connect(websocket_url(ws_url, "outsider", settings)) as outsider,
        RabbitBroker(amqp_url) as broker,
        httpx.AsyncClient(base_url=management_url, auth=("guest", "guest")) as management,
    ):
        for socket in (observer, outsider):
            assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5))["type"] == "ready"

        assert (await set_server_watch(outsider, server_id))["code"] == "forbidden"
        ack = await set_server_watch(observer, server_id)
        assert (ack["type"], ack["serverId"]) == ("server.watch.set.ack", server_id)
        bindings_path = f"/api/exchanges/%2F/{exchange.name}/bindings/source"
        bindings = (await management.get(bindings_path)).raise_for_status().json()
        assert any(binding["routing_key"] == routing_key for binding in bindings)

        await broker.publish(notice, exchange=exchange, routing_key=routing_key)
        assert json.loads(await asyncio.wait_for(observer.recv(), timeout=5)) == frame
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(outsider.recv(), timeout=0.5)

        ack = await set_server_watch(observer, None)
        assert (ack["type"], ack["serverId"]) == ("server.watch.set.ack", None)
        bindings = (await management.get(bindings_path)).raise_for_status().json()
        assert all(binding["routing_key"] != routing_key for binding in bindings)
        await broker.publish(
            {**notice, "eventId": str(uuid4())},
            exchange=exchange,
            routing_key=routing_key,
            mandatory=False,
        )
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(observer.recv(), timeout=0.5)


async def test_membership_response_distributes_thumbnail_to_server_watchers(
    server_watch_endpoints: tuple[str, str, str],
) -> None:
    """SS se simula por AMQP; MS, Lavin y los WebSockets son reales."""
    ws_url, amqp_url, _ = server_watch_endpoints
    settings = Settings(_env_file=None)
    server_ids = [str(uuid4()), str(uuid4())]
    requests: asyncio.Queue[dict] = asyncio.Queue()
    request_exchange = RabbitExchange(
        settings.server_requests_exchange, type=ExchangeType.TOPIC, durable=True
    )
    response_exchange = RabbitExchange(
        settings.server_events_exchange, type=ExchangeType.TOPIC, durable=True
    )
    broker = RabbitBroker(amqp_url)

    @broker.subscriber(
        RabbitQueue(
            f"test.membership.{uuid4().hex}",
            exclusive=True,
            auto_delete=True,
            routing_key="server.membership.user-servers.v1",
        ),
        exchange=request_exchange,
        no_reply=True,
    )
    async def capture_request(body: dict) -> None:
        await requests.put(body)

    async with (
        connect(websocket_url(ws_url, "mateo", settings)) as owner,
        connect(websocket_url(ws_url, "observer", settings)) as first,
        connect(websocket_url(ws_url, "observer", settings)) as second,
        connect(websocket_url(ws_url, "observer", settings)) as unrelated,
        broker,
    ):
        await broker.start()
        for socket in (owner, first, second, unrelated):
            assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5))["type"] == "ready"
        for socket, server_id in zip(
            (first, second, unrelated), [*server_ids, str(uuid4())], strict=True
        ):
            assert (await set_server_watch(socket, server_id))["type"] == "server.watch.set.ack"

        event_id = str(uuid4())
        upload_id = str(uuid4())
        frame = {"type": "thumbnail-refresh", "username": "mateo", "uploadId": upload_id}
        await broker.publish(
            {
                "eventId": event_id,
                "source": "users",
                "type": "thumbnail-updated",
                "version": 1,
                "payload": {"username": "mateo", "uploadId": upload_id},
            },
            exchange=RabbitExchange(
                settings.user_events_exchange, type=ExchangeType.TOPIC, durable=True
            ),
            routing_key="users.profile.thumbnail-updated.v1",
        )
        assert json.loads(await asyncio.wait_for(owner.recv(), timeout=5)) == frame
        request = await asyncio.wait_for(requests.get(), timeout=5)
        assert request["type"] == "user-servers-membership-request"
        assert request["payload"] == {
            "username": "mateo",
            "context": {"eventId": event_id, "frame": frame},
        }
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(first.recv(), timeout=0.3)

        await broker.publish(
            {
                "eventId": str(uuid4()),
                "source": "server",
                "type": "user-servers-membership-response",
                "version": 1,
                "correlationId": request["eventId"],
                "payload": {
                    "username": "mateo",
                    "status": "resolved",
                    "serverIds": server_ids,
                    "context": request["payload"]["context"],
                },
            },
            exchange=response_exchange,
            routing_key="server.membership.user-servers-response.v1",
        )
        for socket in (first, second):
            assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5)) == frame
        for socket in (owner, unrelated):
            with pytest.raises(TimeoutError):
                await asyncio.wait_for(socket.recv(), timeout=0.3)
