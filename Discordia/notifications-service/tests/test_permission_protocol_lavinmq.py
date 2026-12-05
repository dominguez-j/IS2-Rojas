import asyncio
import json
import os
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import Channel, ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.inbound.messaging.channel_push import (
    ChannelPushMessaging,
    ChannelPushRuntime,
    server_push_key,
)
from app.adapter.inbound.messaging.chat_push_bindings import CHAT_PUSH_EXCHANGE
from app.adapter.inbound.messaging.permission_contract import (
    AUTH_CHANGED_V2,
    GENERATION_ACTIVATE,
    GENERATION_ALLOCATE,
    GENERATION_RESULT,
    MEMBERSHIP_REQUEST_V2,
    MEMBERSHIP_RESPONSE_V2,
    PERMISSION_RESULT,
    READERS_REQUEST_V2,
    READERS_RESPONSE_V2,
)
from app.adapter.outbound.persistence.binding_projection import SqlAlchemyBindingProjection
from app.adapter.outbound.persistence.permission_protocol import PermissionProtocolStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.adapter.outbound.persistence.push_permission_state import SqlAlchemyPushPermissionState
from app.application.service.durable_channel_push import DurableChannelPush
from app.application.service.permission_work import PermissionWork
from app.application.service.push_installations import PushInstallations


async def test_permissions_v2_over_real_lavinmq(postgres_engine, postgres_sessions):
    url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required")
    env = "test"
    protocol = PermissionProtocolStore(postgres_sessions, env)
    state = SqlAlchemyPushPermissionState(postgres_sessions, env, protocol=protocol)
    projection = SqlAlchemyBindingProjection(
        postgres_engine, postgres_sessions, env, dm_enabled=True
    )
    await projection.bootstrap()
    unique = uuid4().hex
    requests = RabbitExchange(f"test.requests.{unique}", type=ExchangeType.TOPIC, durable=True)
    events = RabbitExchange(f"test.events.{unique}", type=ExchangeType.TOPIC, durable=True)
    async with RabbitBroker(
        url,
        default_channel=Channel(prefetch_count=4, publisher_confirms=True, on_return_raises=True),
    ) as broker:
        messaging = ChannelPushMessaging(
            broker, requests.name, events.name, durable_requests=True, versioned=True
        )
        delivery = AsyncMock()
        service = DurableChannelPush(state, messaging, delivery)
        worker = PermissionWork(
            projection,
            protocol,
            service.lookup_memberships,
            messaging.apply_binding,
            messaging.publish_result,
            AsyncMock(),
        )
        runtime = ChannelPushRuntime(
            service,
            service,
            messaging,
            AsyncMock(),
            env,
            bindings_changed=worker.request,
            protocol=protocol,
        )
        messaging.register(lambda: runtime)
        await broker.start()
        await messaging.setup()
        await broker.declare_exchange(CHAT_PUSH_EXCHANGE)
        replies = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        for routing_key in (
            GENERATION_RESULT,
            MEMBERSHIP_REQUEST_V2,
            PERMISSION_RESULT,
            READERS_REQUEST_V2,
        ):
            await replies.bind(await broker.declare_exchange(requests), routing_key)

        async def send(key, body):
            await broker.publish(
                body, exchange=events, routing_key=key, mandatory=True, persist=True
            )

        async def receive():
            async with asyncio.timeout(5):
                while (message := await replies.get(fail=False)) is None:
                    await asyncio.sleep(0.025)
                await message.ack()
                return json.loads(message.body)

        async def generation(key, **fields):
            request = str(uuid4())
            await send(
                key,
                {
                    "type": key.removesuffix(".v2"),
                    "version": 2,
                    "source": "server",
                    "eventId": request,
                    "operationKey": "bootstrap",
                    **fields,
                },
            )
            result = await receive()
            assert result["correlationId"] == request
            return result["payload"]

        runner = asyncio.create_task(worker.run())
        try:
            assigned = await generation(GENERATION_ALLOCATE)
            assert assigned == {"status": "allocated", "generation": 2, "adoptedGeneration": 1}
            adopted = await generation(GENERATION_ACTIVATE, generation=2)
            assert adopted == {"status": "activated", "generation": 2, "adoptedGeneration": 2}

            change = {
                "eventId": str(uuid4()),
                "type": "server.authorization.changed",
                "version": 2,
                "source": "server",
                "generation": 2,
                "occurredAt": datetime.now(UTC).isoformat(),
                "serverId": str(uuid4()),
                "channelIds": [],
                "usernames": ["ana"],
                "reason": "member_left",
                "readerRevision": 10,
                "membershipRevisions": {"ana": 42},
            }
            await send(AUTH_CHANGED_V2, change)
            lookup = await receive()
            assert lookup["generation"] == 2
            assert lookup["payload"] == {"username": "ana"}
            await send(
                MEMBERSHIP_RESPONSE_V2,
                {
                    "eventId": str(uuid4()),
                    "type": "user-servers-membership-response",
                    "source": "server",
                    "version": 2,
                    "generation": 2,
                    "revision": 43,
                    "correlationId": lookup["eventId"],
                    "payload": {"status": "resolved", "username": "ana", "serverIds": []},
                },
            )
            applied = await receive()
            assert applied["correlationId"] == change["eventId"]
            assert applied["payload"]["status"] == "applied"
            await send(AUTH_CHANGED_V2, change)
            replay = await receive()
            assert replay["eventId"] == applied["eventId"]

            installs = PushInstallations(
                SqlAlchemyPushInstallationRepository(postgres_sessions),
                env,
                timedelta(days=15),
                bindings_changed=worker.request,
            )
            await installs.register(uuid4(), "ana", uuid4(), "android", "test-token", None)
            joined = change | {
                "eventId": str(uuid4()),
                "reason": "member_joined",
                "readerRevision": 11,
                "membershipRevisions": {"ana": 44},
            }
            await send(AUTH_CHANGED_V2, joined)
            lookup = await receive()
            await send(
                MEMBERSHIP_RESPONSE_V2,
                {
                    "eventId": str(uuid4()),
                    "type": "user-servers-membership-response",
                    "source": "server",
                    "version": 2,
                    "generation": 2,
                    "revision": 44,
                    "correlationId": lookup["eventId"],
                    "payload": {
                        "status": "resolved",
                        "username": "ana",
                        "serverIds": [change["serverId"]],
                    },
                },
            )
            applied = await receive()
            assert applied["correlationId"] == joined["eventId"]
            channel = str(uuid4())
            await broker.publish(
                {
                    "eventId": str(uuid4()),
                    "messageId": str(uuid4()),
                    "occurredAt": datetime.now(UTC).isoformat(),
                    "scope": "channel",
                    "serverId": change["serverId"],
                    "channelId": channel,
                    "authorUsername": "bruno",
                    "contentSlice": "test",
                },
                exchange=CHAT_PUSH_EXCHANGE,
                routing_key=server_push_key(UUID(change["serverId"]), channel),
                mandatory=True,
                persist=True,
            )
            reader_lookup = await receive()
            await send(
                READERS_RESPONSE_V2,
                {
                    "eventId": str(uuid4()),
                    "type": "channel-readers-response",
                    "source": "server",
                    "version": 2,
                    "generation": 2,
                    "revision": 11,
                    "correlationId": reader_lookup["eventId"],
                    "payload": {
                        "status": "resolved",
                        "serverId": change["serverId"],
                        "channelId": channel,
                        "usernames": ["ana"],
                        "nextCursor": None,
                    },
                },
            )
            async with asyncio.timeout(5):
                while not delivery.execute_channel.await_count:
                    await asyncio.sleep(0.025)
            assert delivery.execute_channel.await_args.args[1] == ["ana"]
        finally:
            runner.cancel()
            with pytest.raises(asyncio.CancelledError):
                await runner
