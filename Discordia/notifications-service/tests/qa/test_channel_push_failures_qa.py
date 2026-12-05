import asyncio
import json
from collections.abc import AsyncIterator
from dataclasses import dataclass
from datetime import UTC, datetime
from uuid import uuid4

import httpx
import pytest
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from tests.qa.conftest import QaStack
from tests.qa.test_chat_push_qa import (
    PUSH_EXCHANGE,
    fixture_headers,
    simulated_attempts,
    wait_for_binding,
)

SERVER_QUEUE = "notifications.message.created.server.v1"
READERS_REQUEST = "server.channel.readers.v2"
READERS_RESPONSE = "server.channel.readers-response.notifications.v2"


@dataclass(frozen=True)
class ChannelCase:
    stack: QaStack
    client: httpx.AsyncClient
    broker: RabbitBroker
    owner: str
    reader: str
    server: str
    channel: str
    default_role: int

    @property
    def base(self) -> str:
        return self.stack.endpoints["ss"] + "/api/v1/servers"

    @property
    def headers(self) -> dict[str, str]:
        return fixture_headers(self.stack, self.owner)

    async def generation(self) -> str:
        return (
            await asyncio.to_thread(self.stack.permission_invalidation, self.server, self.channel)
            or "0"
        )

    async def invalidated(self, previous: str) -> None:
        async with asyncio.timeout(15):
            while await self.generation() == previous:
                await asyncio.sleep(0.2)

    async def send(self) -> str:
        message = str(uuid4())
        await self.broker.publish(
            {
                "eventId": str(uuid4()),
                "messageId": message,
                "occurredAt": datetime.now(UTC).isoformat(),
                "scope": "channel",
                "serverId": self.server,
                "channelId": self.channel,
                "authorUsername": self.owner,
                "contentSlice": "QA channel event",
            },
            exchange=RabbitExchange(PUSH_EXCHANGE, type=ExchangeType.TOPIC, durable=True),
            routing_key=f"message.notification.server.{self.server}.canal.{self.channel}.v1",
        )
        return message

    async def attempts(self, message: str) -> int:
        return await asyncio.to_thread(simulated_attempts, self.stack, message)

    async def warm(self) -> str:
        message = await self.send()
        async with asyncio.timeout(15):
            while not await self.attempts(message):
                await asyncio.sleep(0.2)
        assert await self.attempts(message) == 1
        generation = await self.generation()
        assert self.reader in json.loads(
            await asyncio.to_thread(
                self.stack.permission_snapshot, self.server, self.channel, generation
            )
        )
        return generation

    async def witness(self, exchange: str, routing_key: str):
        topic = await self.broker.declare_exchange(
            RabbitExchange(exchange, type=ExchangeType.TOPIC, durable=True)
        )
        queue = await self.broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        await queue.bind(topic, routing_key)
        return queue

    async def readers(self, witness):
        async with asyncio.timeout(15):
            while True:
                delivery = await witness.get(fail=False)
                if delivery is not None:
                    payload = json.loads(delivery.body)["payload"]
                    await delivery.ack()
                    if payload["channelId"] == self.channel:
                        return payload
                await asyncio.sleep(0.1)

    async def wait_until_consumed(self) -> None:
        async with (
            httpx.AsyncClient(base_url=self.stack.management, auth=("guest", "guest")) as client,
            asyncio.timeout(15),
        ):
            while True:
                response = (await client.get(f"/api/queues/%2F/{SERVER_QUEUE}")).raise_for_status()
                if response.json()["messages"] == 0:
                    return
                await asyncio.sleep(0.25)


@pytest.fixture
async def channel_case(qa_stack: QaStack, qa_id: str) -> AsyncIterator[ChannelCase]:
    owner, reader = f"owner-{qa_id}", f"reader-{qa_id}"
    base = qa_stack.endpoints["ss"] + "/api/v1/servers"
    owner_headers = fixture_headers(qa_stack, owner)
    reader_headers = fixture_headers(qa_stack, reader)
    async with httpx.AsyncClient(timeout=15) as client, RabbitBroker(qa_stack.amqp) as broker:
        server = await client.post(base + "/", headers=owner_headers, json={"name": owner})
        assert server.status_code == 201, server.text
        server_id = server.json()["serverId"]
        default_role = server.json()["defaultRoleId"]
        channel = await client.post(
            base + "/channels",
            headers=owner_headers,
            json={"serverId": server_id, "name": "qa-text", "type": "TEXT"},
        )
        assert channel.status_code == 201, channel.text
        invite = await client.post(f"{base}/{server_id}/invitations", headers=owner_headers)
        assert invite.status_code == 201, invite.text
        joined = await client.post(
            f"{base}/invitations/{invite.json()['token']}/join", headers=reader_headers
        )
        assert joined.status_code == 200, joined.text
        installed = await client.put(
            qa_stack.endpoints["ns"] + f"/api/v1/notifications/installations/{uuid4()}",
            headers=reader_headers,
            json={"platform": "android", "token": f"ExpoPushToken[{reader}]"},
        )
        assert installed.status_code == 204, installed.text
        await wait_for_binding(
            qa_stack, f"message.notification.server.{server_id}.canal.*.v1", SERVER_QUEUE
        )
        yield ChannelCase(
            qa_stack,
            client,
            broker,
            owner,
            reader,
            server_id,
            channel.json()["channelId"],
            default_role,
        )


async def test_role_change_invalidates_cached_readers(channel_case: ChannelCase) -> None:
    case = channel_case
    roles = f"{case.base}/{case.server}/roles"
    before_override = await case.generation()
    blocked = await case.client.patch(
        f"{case.base}/channels/{case.channel}/roles/{case.default_role}/permissions",
        headers=case.headers,
        json={"permissions": []},
    )
    assert blocked.status_code == 200, blocked.text
    await case.invalidated(before_override)
    role = await case.client.post(
        roles,
        headers=case.headers,
        json={"name": "QA reader", "color": "#123456", "permissions": ["view_channels"]},
    )
    assert role.status_code == 201, role.text
    role_id = role.json()["roleId"]
    before_assignment = await case.generation()
    assigned = await case.client.post(
        f"{case.base}/{case.server}/members/{case.reader}/roles/{role_id}", headers=case.headers
    )
    assert assigned.is_success, assigned.text
    await case.invalidated(before_assignment)
    await case.warm()

    previous = await case.generation()
    changes = await case.witness("server.events", "server.authorization.changed.v2")
    changed = await case.client.patch(
        f"{roles}/{role_id}", headers=case.headers, json={"permissions": []}
    )
    assert changed.status_code == 200, changed.text
    async with asyncio.timeout(15):
        while True:
            changed_event = await changes.get(fail=False)
            if changed_event is not None:
                payload = json.loads(changed_event.body)
                await changed_event.ack()
                if payload["serverId"] == case.server and payload["reason"] == "role_updated":
                    assert not payload["channelIds"] or case.channel in payload["channelIds"], (
                        payload
                    )
                    break
            await asyncio.sleep(0.1)
    await case.invalidated(previous)
    witness = await case.witness("server.events", READERS_RESPONSE)
    message = await case.send()
    response = await case.readers(witness)
    assert response["status"] == "resolved"
    assert response["usernames"] == [case.owner]
    await case.wait_until_consumed()
    assert await case.attempts(message) == 0


async def test_deleted_channel_rejects_late_event(channel_case: ChannelCase) -> None:
    case = channel_case
    await case.warm()
    previous = await case.generation()
    deleted = await case.client.delete(f"{case.base}/channels/{case.channel}", headers=case.headers)
    assert deleted.status_code == 204, deleted.text
    await case.invalidated(previous)
    witness = await case.witness("server.events", READERS_RESPONSE)
    message = await case.send()
    assert (await case.readers(witness))["status"] == "not_found"
    await case.wait_until_consumed()
    assert await case.attempts(message) == 0


async def test_ss_outage_uses_live_cache_and_expires_pending_events(
    channel_case: ChannelCase,
) -> None:
    case = channel_case
    generation = await case.warm()
    await asyncio.to_thread(case.stack.service, "stop", "ss")
    try:
        await case.warm()
        # Shorten this entry only; keep the real 15-second lifetime of pending work.
        await asyncio.to_thread(
            case.stack.expire_permission_snapshot, case.server, case.channel, generation
        )
        async with asyncio.timeout(5):
            while await asyncio.to_thread(
                case.stack.permission_snapshot, case.server, case.channel, generation
            ):
                await asyncio.sleep(0.15)

        witness = await case.witness("request-to.server", READERS_REQUEST)
        first, second = await case.send(), await case.send()

        async def waiters() -> int:
            return await asyncio.to_thread(
                case.stack.permission_waiters, case.server, case.channel, generation
            )

        async with asyncio.timeout(10):
            while await waiters() != 2:
                await asyncio.sleep(0.15)
        await case.wait_until_consumed()
        async with asyncio.timeout(5):
            while (request := await witness.get(fail=False)) is None:
                await asyncio.sleep(0.1)
        assert json.loads(request.body)["payload"]["channelId"] == case.channel
        await request.ack()
        assert await witness.get(fail=False) is None
        async with asyncio.timeout(20):
            while await waiters():
                await asyncio.sleep(0.3)
    finally:
        await asyncio.to_thread(case.stack.service, "start", "ss")
    async with asyncio.timeout(60):
        while True:
            try:
                if (await case.client.get(case.stack.endpoints["ss"] + "/readyz")).is_success:
                    break
            except httpx.RequestError:
                pass
            await asyncio.sleep(0.3)
    await case.warm()
    assert await case.attempts(first) == await case.attempts(second) == 0
