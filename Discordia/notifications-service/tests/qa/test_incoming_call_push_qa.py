import asyncio
import json
from collections.abc import Callable
from datetime import UTC, datetime, timedelta
from urllib.parse import urlencode
from uuid import UUID, uuid4

import httpx
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from websockets.asyncio.client import ClientConnection, connect

from app.adapter.inbound.messaging.incoming_call import QUEUE, ROUTING_KEY
from tests.qa.conftest import QaStack
from tests.qa.test_chat_push_qa import access_token, fixture_headers, wait_for_socket_ready


async def receive(socket: ClientConnection, matches: Callable[[dict], bool]) -> dict:
    async with asyncio.timeout(10):
        while True:
            frame = json.loads(await socket.recv())
            if matches(frame):
                return frame


def simulated_calls(stack: QaStack, call_id: str) -> int:
    return sum(
        entry.get("event", {}).get("action") == "push.call.simulated"
        and entry.get("call_id") == call_id
        for line in stack.logs("ns").splitlines()
        if (body := line.partition("|")[2]).lstrip().startswith("{")
        for entry in (json.loads(body),)
    )


async def wait_for_ack(stack: QaStack) -> None:
    async with httpx.AsyncClient(base_url=stack.management, auth=("guest", "guest")) as client:
        async with asyncio.timeout(10):
            while True:
                queue = (
                    (await client.get(f"/api/queues/%2F/{QUEUE.name}")).raise_for_status().json()
                )
                if queue["messages"] == 0:
                    return
                await asyncio.sleep(0.1)


async def test_voice_call_sends_one_push_and_keeps_websocket_signal(
    qa_stack: QaStack, qa_id: str
) -> None:
    caller, callee = f"caller-{qa_id}", f"callee-{qa_id}"
    endpoints = qa_stack.endpoints
    calls = endpoints["vs"] + "/api/v1/voice/calls"
    ns = endpoints["ns"] + "/api/v1/notifications"
    ws = endpoints["ms"].replace("http:", "ws:", 1) + "/api/v1/ws"
    caller_headers = fixture_headers(qa_stack, caller)
    callee_headers = fixture_headers(qa_stack, callee)
    callee_destination = uuid4()

    async with httpx.AsyncClient(timeout=10) as client, RabbitBroker(qa_stack.amqp) as broker:
        for username in (caller, callee):
            created = await client.post(
                endpoints["us"] + "/api/v1/users/",
                json={
                    "username": username,
                    "email": f"{username}@example.test",
                    "password": f"LocalQaA1-{qa_id}",
                },
            )
            assert created.status_code == 201, created.text

        installations = (
            (caller, caller_headers, uuid4()),
            (callee, callee_headers, callee_destination),
        )
        for username, headers, destination_id in installations:
            registered = await client.put(
                f"{ns}/installations/{destination_id}",
                headers=headers,
                json={"platform": "android", "token": f"ExpoPushToken[qa-{username}]"},
            )
            assert registered.status_code == 204, registered.text

        paused = f"{ns}/installations/{uuid4()}"
        registered = await client.put(
            paused,
            headers=callee_headers,
            json={"platform": "android", "token": f"ExpoPushToken[qa-paused-{qa_id}]"},
        )
        assert registered.status_code == 204, registered.text
        changed = await client.patch(
            paused,
            headers={**callee_headers, "If-Match": registered.headers["ETag"]},
            json={"paused": True},
        )
        assert changed.status_code == 204, changed.text

        exchange = RabbitExchange("voice.events", type=ExchangeType.TOPIC, durable=True)
        topic = await broker.declare_exchange(exchange)
        witness = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        await witness.bind(topic, ROUTING_KEY)
        caller_query = urlencode({"access_token": access_token(qa_stack, caller)})
        callee_query = urlencode({"access_token": access_token(qa_stack, callee)})
        async with (
            connect(f"{ws}?{caller_query}") as author,
            connect(f"{ws}?{callee_query}") as reader,
        ):
            await wait_for_socket_ready(author, caller)
            await wait_for_socket_ready(reader, callee)
            nonce = str(uuid4())
            await author.send(
                json.dumps(
                    {
                        "type": "dm.send",
                        "recipientUsername": callee,
                        "content": "QA call",
                        "nonce": nonce,
                    }
                )
            )
            ack = await receive(author, lambda frame: frame.get("nonce") == nonce)
            assert ack["type"] == "ack", ack
            request = {"conversationId": ack["conversationId"], "video": True}
            started = await client.post(calls, headers=caller_headers, json=request)
            assert started.status_code == 201, started.text
            call = started.json()["call"]
            call_id = call["callId"]
            assert call["status"] == "RINGING"

            async with asyncio.timeout(10):
                while (delivery := await witness.get(fail=False)) is None:
                    await asyncio.sleep(0.1)
            event = json.loads(delivery.body)
            await delivery.ack()
            assert event["eventId"] == call_id
            assert event["payload"]["recipient"] == callee
            assert event["payload"]["video"] is True
            deadline = datetime.fromisoformat(event["payload"]["expiresAt"])
            assert deadline > datetime.now(UTC)

            def matches_call(frame: dict) -> bool:
                return frame["type"] == "call-refresh" and frame["callId"] == call_id

            for socket in (author, reader):
                await receive(socket, matches_call)

            async with asyncio.timeout(10):
                while simulated_calls(qa_stack, call_id) == 0:
                    await asyncio.sleep(0.25)
            assert simulated_calls(qa_stack, call_id) == 1

            repeated = await client.post(calls, headers=caller_headers, json=request)
            assert repeated.status_code == 201, repeated.text
            assert repeated.json()["call"]["callId"] == call_id
            assert deadline > datetime.now(UTC)
            await broker.publish(event, exchange=exchange, routing_key=ROUTING_KEY)

            expired_id = str(uuid4())
            expires = datetime.now(UTC) - timedelta(seconds=1)
            expired_event = {
                **event,
                "eventId": expired_id,
                "payload": {
                    **event["payload"],
                    "callId": expired_id,
                    "occurredAt": (expires - timedelta(seconds=30)).isoformat(),
                    "expiresAt": expires.isoformat(),
                },
            }
            await broker.publish(expired_event, exchange=exchange, routing_key=ROUTING_KEY)
            await wait_for_ack(qa_stack)
            assert simulated_calls(qa_stack, call_id) == 1
            assert simulated_calls(qa_stack, expired_id) == 0
            assert qa_stack.call_destinations(UUID(call_id)) == f"{callee}:{callee_destination}"
            assert qa_stack.call_destinations(UUID(expired_id)) == ""

            rejected = await client.post(f"{calls}/{call_id}/reject", headers=callee_headers)
            assert rejected.status_code == 200, rejected.text
            assert rejected.json()["status"] == "REJECTED"
            await receive(author, matches_call)
            await receive(reader, matches_call)
            assert simulated_calls(qa_stack, call_id) == 1
