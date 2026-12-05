import asyncio
import json
from urllib.parse import urlencode
from uuid import uuid4

import httpx
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from websockets.asyncio.client import connect

from tests.qa.conftest import QaStack
from tests.qa.test_chat_push_qa import (
    access_token,
    fixture_headers,
    simulated_attempts,
    wait_for_binding,
    wait_for_socket_ready,
)


async def test_channel_push_uses_ss_readers_and_invalidates_on_expulsion(
    qa_stack: QaStack, qa_id: str
) -> None:
    owner, reader, outsider = (f"{role}-{qa_id}" for role in ("owner", "reader", "outside"))
    endpoints = qa_stack.endpoints
    server_api = endpoints["ss"] + "/api/v1/servers"
    notifications = endpoints["ns"] + "/api/v1/notifications"

    def headers(username: str) -> dict[str, str]:
        return fixture_headers(qa_stack, username)

    owner_headers = headers(owner)
    async with httpx.AsyncClient(timeout=15) as client:
        server = await client.post(server_api + "/", headers=headers(owner), json={"name": owner})
        assert server.status_code == 201, server.text
        server_id = server.json()["serverId"]
        channel = await client.post(
            server_api + "/channels",
            headers=headers(owner),
            json={"serverId": server_id, "name": "qa-text", "type": "TEXT"},
        )
        assert channel.status_code == 201, channel.text
        channel_id = channel.json()["channelId"]
        invite = await client.post(f"{server_api}/{server_id}/invitations", headers=headers(owner))
        assert invite.status_code == 201, invite.text
        joined = await client.post(
            f"{server_api}/invitations/{invite.json()['token']}/join", headers=headers(reader)
        )
        assert joined.status_code == 200, joined.text
        owner_installation = uuid4()
        owner_etag = None
        for username in (owner, reader, outsider):
            installation = owner_installation if username == owner else uuid4()
            installed = await client.put(
                f"{notifications}/installations/{installation}",
                headers=owner_headers if username == owner else headers(username),
                json={"platform": "android", "token": f"ExpoPushToken[{username}]"},
            )
            assert installed.status_code == 204, installed.text
            if username == owner:
                owner_etag = installed.headers["ETag"]
        binding = f"message.notification.server.{server_id}.canal.*.v1"
        queue = "notifications.message.created.server.v1"
        await wait_for_binding(qa_stack, binding, queue)

        url = endpoints["ms"].replace("http:", "ws:", 1) + "/api/v1/ws"
        async with connect(
            f"{url}?{urlencode({'access_token': access_token(qa_stack, owner)})}"
        ) as socket:
            await wait_for_socket_ready(socket, owner)

            async def send() -> str:
                nonce = str(uuid4())
                await socket.send(
                    json.dumps(
                        {
                            "type": "message.send",
                            "channelId": channel_id,
                            "content": "QA channel",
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

            async def wait_for_attempt(message_id: str) -> None:
                async with asyncio.timeout(15):
                    while not simulated_attempts(qa_stack, message_id):
                        await asyncio.sleep(0.25)
                assert simulated_attempts(qa_stack, message_id) == 1

            await wait_for_attempt(await send())
            for scope, target in (("channel", channel_id), ("server", server_id), ("user", owner)):
                url = f"{notifications}/mutes/{scope}/{target}"
                mute = await client.put(url, headers=headers(reader), json={"duration": ""})
                assert mute.status_code == 200, mute.text
                assert mute.json()["muted"] is True
                muted_message = await send()
                async with (
                    httpx.AsyncClient(
                        base_url=qa_stack.management, auth=("guest", "guest")
                    ) as management,
                    asyncio.timeout(10),
                ):
                    while True:
                        status = (
                            await management.get(f"/api/queues/%2F/{queue}")
                        ).raise_for_status()
                        if status.json()["messages"] == 0:
                            break
                        await asyncio.sleep(0.25)
                assert simulated_attempts(qa_stack, muted_message) == 0
                assert (await client.delete(url, headers=headers(reader))).status_code == 204
                await wait_for_attempt(await send())

            before_kick = await asyncio.to_thread(qa_stack.permission_generation, server_id)
            kicked = await client.delete(
                f"{server_api}/{server_id}/members/{reader}", headers=headers(owner)
            )
            assert kicked.status_code == 204, kicked.text
            # The owner still has an ON. Wait for NS to invalidate the warmed audience.
            async with asyncio.timeout(15):
                while True:
                    generation = await asyncio.to_thread(qa_stack.permission_generation, server_id)
                    if generation and generation != before_kick:
                        break
                    await asyncio.sleep(0.25)

            async with RabbitBroker(qa_stack.amqp) as broker:
                events = await broker.declare_exchange(
                    RabbitExchange("server.events", type=ExchangeType.TOPIC, durable=True)
                )
                witness = await broker.declare_queue(
                    RabbitQueue("", exclusive=True, auto_delete=True)
                )
                await witness.bind(events, "server.channel.readers-response.notifications.v2")
                after_kick = await send()
                async with asyncio.timeout(10):
                    while (response := await witness.get(fail=False)) is None:
                        await asyncio.sleep(0.1)
                payload = json.loads(response.body)["payload"]
                assert payload["channelId"] == channel_id
                assert payload["usernames"] == [owner]
                await response.ack()
            async with asyncio.timeout(10):
                while not await asyncio.to_thread(
                    qa_stack.permission_snapshot,
                    server_id,
                    channel_id,
                    generation,
                ):
                    await asyncio.sleep(0.25)
            assert simulated_attempts(qa_stack, after_kick) == 0

            assert owner_etag is not None
            removed = await client.delete(
                f"{notifications}/installations/{owner_installation}",
                headers={**owner_headers, "If-Match": owner_etag},
            )
            assert removed.status_code == 204, removed.text
            await wait_for_binding(qa_stack, binding, queue, present=False)
