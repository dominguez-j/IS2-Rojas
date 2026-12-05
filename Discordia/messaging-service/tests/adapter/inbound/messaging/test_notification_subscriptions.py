import asyncio
import os
from collections import Counter
from dataclasses import replace
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import pytest
from faststream import AckPolicy
from faststream.rabbit import Channel, ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.inbound.messaging.notification_subscriptions import NotificationSubscriptions
from app.adapter.messaging.notification_registry import build_notification_registry


async def test_registers_one_consumer_with_all_selected_versions() -> None:
    registry = build_notification_registry()
    (group,) = registry.select_groups(["users.profile", "users.profile"])
    group = replace(group, versions=frozenset({1, 2}))
    exchange = RabbitExchange("users.custom", type=ExchangeType.TOPIC, durable=True)
    broker = Mock(spec=RabbitBroker)
    consumer = Mock(spec=NotificationConsumer)
    subscriptions = NotificationSubscriptions(broker, consumer, [group], {"users": exchange})
    subscriptions.register()
    await subscriptions.bind()

    broker.subscriber.assert_called_once()
    (queue,) = broker.subscriber.call_args.args
    assert queue.name == group.queue
    assert queue.durable and not queue.exclusive and not queue.auto_delete
    assert queue.arguments["x-message-ttl"] == 30_000
    assert broker.subscriber.call_args.kwargs["no_reply"] is True
    assert broker.subscriber.call_args.kwargs["ack_policy"] == AckPolicy.MANUAL
    callback = broker.subscriber.return_value.call_args.args[0]
    await callback(b"event", Mock())
    assert consumer.process.call_args.args[:2] == (group.queue, b"event")
    broker.connect.assert_awaited_once()
    broker.declare_queue.assert_awaited_once_with(queue)
    broker.declare_exchange.assert_awaited_once_with(exchange)
    declared_queue = broker.declare_queue.return_value
    assert [call.kwargs["routing_key"] for call in declared_queue.bind.call_args_list] == [
        "users.profile.*.v1",
        "users.profile.*.v2",
    ]


async def test_empty_segment_does_not_register_or_connect() -> None:
    registry = build_notification_registry()
    assert registry.select_groups(None) == registry.groups
    with pytest.raises(ValueError, match="unknown.group"):
        registry.select_groups(["unknown.group"])

    broker = Mock(spec=RabbitBroker)
    subscriptions = NotificationSubscriptions(
        broker, Mock(spec=NotificationConsumer), registry.select_groups([]), {}
    )
    subscriptions.register()
    await subscriptions.bind()

    broker.subscriber.assert_not_called()
    broker.connect.assert_not_awaited()


async def test_real_broker_shares_deliveries_between_replicas() -> None:
    url = os.getenv("NOTIFICATION_TEST_AMQP_URL")
    if not url:
        pytest.skip("NOTIFICATION_TEST_AMQP_URL no está configurada")

    suffix = uuid4().hex
    exchange = RabbitExchange(f"test.users.{suffix}", type=ExchangeType.TOPIC, durable=True)
    (group,) = build_notification_registry().select_groups(["users.profile"])
    group = replace(group, queue=f"test.notifications.{suffix}", versions=frozenset({1, 2}))
    delivered: asyncio.Queue[tuple[int, bytes]] = asyncio.Queue()
    release = asyncio.Event()
    brokers = [RabbitBroker(url, default_channel=Channel(prefetch_count=4)) for _ in range(2)]
    started = False

    def make_consumer(replica: int) -> Mock:
        async def process(queue, body, message):
            assert queue == group.queue
            await delivered.put((replica, body))
            await release.wait()
            await message.ack()

        return Mock(spec=NotificationConsumer, process=AsyncMock(side_effect=process))

    try:
        for replica, broker in enumerate(brokers):
            subscriptions = NotificationSubscriptions(
                broker, make_consumer(replica), [group], {"users": exchange}
            )
            subscriptions.register()
            await subscriptions.bind()
            await broker.start()
        started = True
        for index in range(9):
            await brokers[0].publish(
                str(index).encode(),
                exchange=exchange,
                routing_key=f"users.profile.thumbnail-updated.v{index % 2 + 1}",
            )
        await brokers[0].publish(
            b"wrong version",
            exchange=exchange,
            routing_key="users.profile.thumbnail-updated.v3",
            mandatory=False,
        )
        received = [await asyncio.wait_for(delivered.get(), timeout=5) for _ in range(8)]
        assert Counter(replica for replica, _ in received) == {0: 4, 1: 4}
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(delivered.get(), timeout=0.2)
        release.set()
        received.append(await asyncio.wait_for(delivered.get(), timeout=5))
        assert {body for _, body in received} == {str(index).encode() for index in range(9)}
        with pytest.raises(TimeoutError):
            await asyncio.wait_for(delivered.get(), timeout=0.2)

        await brokers[0].stop()
        await brokers[1].publish(
            b"remaining", exchange=exchange, routing_key="users.profile.thumbnail-updated.v1"
        )
        assert await asyncio.wait_for(delivered.get(), timeout=5) == (1, b"remaining")
    finally:
        release.set()
        if started:
            queue = await brokers[1].declare_queue(RabbitQueue(group.queue, declare=False))
            await queue.delete(if_unused=False, if_empty=False)
            await (await brokers[1].declare_exchange(exchange)).delete(if_unused=False)
        for broker in brokers:
            await broker.stop()
