import asyncio
import json
from contextlib import AsyncExitStack
from uuid import UUID, uuid4

import httpx
import pytest
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.outbound.messaging.audience_publisher import RabbitAudiencePublisher
from app.application.model.notification import ChannelRefreshFrame
from app.core.config import Settings
from tests.integration.conftest import NotificationStack
from tests.integration.server_service_stub import CHANNEL_ID
from tests.integration.test_notification_websocket import websocket_url


async def ready_socket(stack, url, username, settings):
    from websockets.asyncio.client import connect

    socket = await stack.enter_async_context(connect(websocket_url(url, username, settings)))
    assert json.loads(await asyncio.wait_for(socket.recv(), 5))["type"] == "ready"
    # El lector comienza después de cargar los intereses de actividad.
    await socket.send(json.dumps({"type": "ping"}))
    assert json.loads(await asyncio.wait_for(socket.recv(), 5))["type"] == "pong"
    return socket


async def test_three_instances_distribute_one_source_event_to_the_owners_replicas(
    replicated_notification_stack: NotificationStack,
):
    endpoints = replicated_notification_stack
    settings = Settings(_env_file=None)
    requests: asyncio.Queue[dict] = asyncio.Queue()
    broker = RabbitBroker(endpoints.amqp)

    @broker.subscriber(
        RabbitQueue(
            f"test.requests.{uuid4().hex}",
            exclusive=True,
            auto_delete=True,
            routing_key="server.membership.user-servers.v1",
        ),
        exchange=RabbitExchange(
            settings.server_requests_exchange, type=ExchangeType.TOPIC, durable=True
        ),
        no_reply=True,
    )
    async def capture(body: dict):
        await requests.put(body)

    async with AsyncExitStack() as stack:
        sockets = [
            await ready_socket(stack, url, username, settings)
            for url, username in zip(endpoints.websockets, ("mateo", "mateo", "lucia"), strict=True)
        ]
        await stack.enter_async_context(broker)
        await broker.start()
        async with httpx.AsyncClient(
            base_url=endpoints.management, auth=("guest", "guest")
        ) as client:
            queue = (
                (await client.get("/api/queues/%2F/messaging.realtime.users.profile"))
                .raise_for_status()
                .json()
            )
            assert queue["consumers"] == 3
        event_id = str(uuid4())
        upload_id = str(uuid4())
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
        for socket in sockets[:2]:
            assert json.loads(await asyncio.wait_for(socket.recv(), 5)) == {
                "type": "thumbnail-refresh",
                "username": "mateo",
                "uploadId": upload_id,
            }
        request = await asyncio.wait_for(requests.get(), 5)
        assert request["payload"]["context"]["eventId"] == event_id
        # Cada socket dueño recibe una sola copia y solo se ejecuta un followup de origen.
        for socket in sockets:
            with pytest.raises(TimeoutError):
                await asyncio.wait_for(socket.recv(), 0.3)
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(requests.get(), 0.3)


async def test_three_instances_dispatch_all_channel_modes_without_duplicates(
    replicated_notification_stack: NotificationStack,
):
    endpoints = replicated_notification_stack
    settings = Settings(_env_file=None)
    async with AsyncExitStack() as stack:
        subscribers = await ready_socket(
            stack, endpoints.websockets[0], "channel-subscriber", settings
        )
        observers = await ready_socket(stack, endpoints.websockets[1], "channel-observer", settings)
        both = await ready_socket(stack, endpoints.websockets[2], "channel-both", settings)
        neither = await ready_socket(stack, endpoints.websockets[2], "channel-neither", settings)
        for socket in (subscribers, both):
            await socket.send(json.dumps({"type": "subscribe", "channelId": CHANNEL_ID}))
            ack = json.loads(await asyncio.wait_for(socket.recv(), 5))
            assert ack["type"] == "subscribed", ack
        broker = await stack.enter_async_context(RabbitBroker(endpoints.amqp))
        publisher = RabbitAudiencePublisher(
            broker,
            RabbitExchange(
                settings.messaging_events_exchange, type=ExchangeType.DIRECT, durable=True
            ),
        )
        frame = ChannelRefreshFrame(channelId=UUID(CHANNEL_ID))
        sockets = {
            "subscribers": subscribers,
            "observers": observers,
            "both": both,
            "neither": neither,
        }
        for mode, expected in [
            ("subscribers", {"subscribers", "both"}),
            ("observers", {"observers"}),
            ("all", {"subscribers", "observers", "both"}),
        ]:
            assert await publisher.publish_to_channel(
                UUID(CHANNEL_ID), uuid4(), frame, delivery=mode
            )
            for name in expected:
                assert json.loads(
                    await asyncio.wait_for(sockets[name].recv(), 5)
                ) == frame.model_dump(by_alias=True, mode="json")
            for socket in sockets.values():
                with pytest.raises(TimeoutError):
                    await asyncio.wait_for(socket.recv(), 0.2)
