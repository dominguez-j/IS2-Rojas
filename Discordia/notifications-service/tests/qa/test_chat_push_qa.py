import asyncio
import json
from base64 import urlsafe_b64encode
from datetime import UTC, datetime, timedelta
from urllib.parse import urlencode
from uuid import uuid4

import httpx
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from jose import jwt
from websockets.asyncio.client import ClientConnection, connect

from tests.qa.conftest import QaStack

DM_QUEUE = "notifications.message.created.dm.v1"
PUSH_EXCHANGE = "notifications.message.created.v1"


def access_token(stack: QaStack, username: str) -> str:
    return jwt.encode(
        {
            "sub": username,
            "sid": str(uuid4()),
            "iss": "https://gateway.discordia.local",
            "exp": datetime.now(UTC) + timedelta(minutes=10),
        },
        stack.jwt_secret,
        algorithm="HS256",
    )


def fixture_headers(stack: QaStack, username: str) -> dict[str, str]:
    token = access_token(stack, username)
    return {
        "Authorization": f"Bearer {token}",
        "X-Discordia-Username": username,
        "X-Discordia-Session-Id": jwt.get_unverified_claims(token)["sid"],
    }


async def wait_for_socket_ready(socket: ClientConnection, username: str) -> None:
    async with asyncio.timeout(5):
        while True:
            frame = json.loads(await socket.recv())
            if frame["type"] == "presence-refresh":
                continue
            assert frame == {"type": "ready", "username": username}, frame
            return


async def wait_for_binding(
    stack: QaStack, key: str, queue: str = DM_QUEUE, *, present: bool = True
) -> None:
    async with httpx.AsyncClient(base_url=stack.management, auth=("guest", "guest")) as client:
        async with asyncio.timeout(20):
            while True:
                response = await client.get(f"/api/exchanges/%2F/{PUSH_EXCHANGE}/bindings/source")
                if (
                    response.is_success
                    and any(
                        item["routing_key"] == key and item["destination"] == queue
                        for item in response.json()
                    )
                    == present
                ):
                    return
                await asyncio.sleep(0.25)


def simulated_attempts(stack: QaStack, message_id: str) -> int:
    count = 0
    for line in stack.logs("ns").splitlines():
        _, _, payload = line.partition("|")
        if payload.lstrip().startswith("{"):
            entry = json.loads(payload)
            if (
                entry.get("event", {}).get("action") == "push.chat.simulated"
                and entry.get("message_id") == message_id
            ):
                count += 1
    return count


async def test_dm_from_ms_reaches_ns_and_respects_mute(qa_stack: QaStack, qa_id: str) -> None:
    author, recipient = f"author-{qa_id}", f"reader-{qa_id}"
    headers = fixture_headers(qa_stack, recipient)
    endpoints = qa_stack.endpoints

    async with httpx.AsyncClient(timeout=15) as client:
        for username in (author, recipient):
            response = await client.post(
                endpoints["us"] + "/api/v1/users/",
                json={
                    "username": username,
                    "email": f"{username}@example.test",
                    "password": f"LocalQaA1-{qa_id}",
                },
            )
            assert response.status_code == 201, response.text
        for platform in ("android", "ios"):
            response = await client.put(
                endpoints["ns"] + f"/api/v1/notifications/installations/{uuid4()}",
                headers=headers,
                json={"platform": platform, "token": f"ExpoPushToken[qa-{platform}-{qa_id}]"},
            )
            assert response.status_code == 204, response.text

        segment = urlsafe_b64encode(recipient.encode()).decode().rstrip("=")
        routing_key = f"message.notification.dm.{segment}.v1"
        await wait_for_binding(qa_stack, routing_key)

        url = endpoints["ms"].replace("http:", "ws:", 1) + "/api/v1/ws"
        query = urlencode({"access_token": access_token(qa_stack, author)})
        async with connect(f"{url}?{query}") as socket:
            await wait_for_socket_ready(socket, author)

            async def send_dm() -> str:
                nonce = str(uuid4())
                await socket.send(
                    json.dumps(
                        {
                            "type": "dm.send",
                            "recipientUsername": recipient,
                            "content": f"QA {qa_id}",
                            "nonce": nonce,
                        }
                    )
                )
                async with asyncio.timeout(10):
                    while True:
                        frame = json.loads(await socket.recv())
                        if frame.get("nonce") == nonce and frame["type"] in {"ack", "error"}:
                            assert frame["type"] == "ack", frame
                            return frame["messageId"]

            first = await send_dm()
            async with asyncio.timeout(15):
                while simulated_attempts(qa_stack, first) < 2:
                    await asyncio.sleep(0.25)
            assert simulated_attempts(qa_stack, first) == 2

            mute = await client.put(
                endpoints["ns"] + f"/api/v1/notifications/mutes/user/{author}",
                headers=headers,
                json={"duration": ""},
            )
            assert mute.status_code == 200, mute.text
            async with RabbitBroker(qa_stack.amqp) as broker:
                topic = await broker.declare_exchange(
                    RabbitExchange(PUSH_EXCHANGE, type=ExchangeType.TOPIC, durable=True)
                )
                witness = await broker.declare_queue(
                    RabbitQueue("", exclusive=True, auto_delete=True)
                )
                await witness.bind(topic, routing_key)
                muted = await send_dm()
                async with asyncio.timeout(5):
                    while (delivery := await witness.get(fail=False)) is None:
                        await asyncio.sleep(0.1)
                assert json.loads(delivery.body)["messageId"] == muted
                await delivery.ack()
            # Wait for NS to acknowledge the event before checking its delivery attempts.
            async with httpx.AsyncClient(
                base_url=qa_stack.management, auth=("guest", "guest")
            ) as management:
                async with asyncio.timeout(15):
                    while True:
                        queue = (
                            (await management.get(f"/api/queues/%2F/{DM_QUEUE}"))
                            .raise_for_status()
                            .json()
                        )
                        if queue["messages"] == 0:
                            break
                        await asyncio.sleep(0.25)
            assert simulated_attempts(qa_stack, muted) == 0


async def test_ss_answers_a_readers_request(qa_stack: QaStack, qa_id: str) -> None:
    username = f"owner-{qa_id}"
    headers = fixture_headers(qa_stack, username)
    base = qa_stack.endpoints["ss"] + "/api/v1/servers/"
    async with httpx.AsyncClient(timeout=15) as client:
        server = await client.post(base, headers=headers, json={"name": f"qa-{qa_id}"})
        assert server.status_code == 201, server.text
        server_id = server.json()["serverId"]
        channel = await client.post(
            base + "channels",
            headers=headers,
            json={"serverId": server_id, "name": "qa-text", "type": "TEXT"},
        )
        assert channel.status_code == 201, channel.text
        channel_id = channel.json()["channelId"]

    async with RabbitBroker(qa_stack.amqp) as broker:
        events = await broker.declare_exchange(
            RabbitExchange("server.events", type=ExchangeType.TOPIC, durable=True)
        )
        witness = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        await witness.bind(events, "server.channel.readers-response.notifications.v1")
        request_id = str(uuid4())
        await broker.publish(
            {
                "eventId": request_id,
                "source": "notifications",
                "version": 1,
                "type": "channel-readers-request",
                "payload": {"serverId": server_id, "channelId": channel_id},
            },
            exchange=RabbitExchange("request-to.server", type=ExchangeType.TOPIC, durable=True),
            routing_key="server.channel.readers.v1",
        )
        async with asyncio.timeout(10):
            while (delivery := await witness.get(fail=False)) is None:
                await asyncio.sleep(0.1)
        assert delivery.correlation_id == request_id
        payload = json.loads(delivery.body)["payload"]
        assert payload == {
            "serverId": server_id,
            "channelId": channel_id,
            "status": "resolved",
            "usernames": [username],
            "nextCursor": None,
        }
        await delivery.ack()
