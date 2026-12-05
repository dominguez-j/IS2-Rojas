import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.messaging.notification_contracts import AudienceNotice
from app.adapter.messaging.notification_registry import build_notification_registry
from app.adapter.messaging.topology import message_events_exchange
from app.adapter.outbound.messaging.audience_publisher import RabbitAudiencePublisher

QUEUE = "messaging.realtime.voice.calls"
ROUTE = "voice.calls.call-updated.v1"
EVENT_ID = UUID("5f0d3c1e-8a8e-4c55-9d1e-3b7a9f3a2c11")
CALL_ID = UUID("00000000-0000-0000-0000-0000000000c1")
EVENT = {
    "eventId": str(EVENT_ID),
    "source": "voice",
    "type": "call-updated",
    "version": 1,
    "payload": {"callId": str(CALL_ID), "caller": "alice", "callee": "bob"},
}


def delivery(routing_key: str) -> SimpleNamespace:
    return SimpleNamespace(
        raw_message=SimpleNamespace(routing_key=routing_key),
        message_id=str(EVENT_ID),
        ack=AsyncMock(),
    )


def test_voice_calls_group_binds_every_type_of_version_one() -> None:
    (group,) = build_notification_registry().select_groups(["voice.calls"])

    assert group.queue == QUEUE
    assert group.bindings == ("voice.calls.*.v1",)


async def test_call_update_reaches_the_sockets_of_both_participants_only() -> None:
    broker = RabbitBroker()
    publish = AsyncMock(return_value=True)
    broker.publish = publish
    exchange = message_events_exchange("messaging.events.v2")
    consumer = NotificationConsumer(
        build_notification_registry(), RabbitAudiencePublisher(broker, exchange)
    )
    incoming = delivery(ROUTE)

    await consumer.process(QUEUE, json.dumps(EVENT).encode(), incoming)

    incoming.ack.assert_awaited_once()
    assert [call.kwargs["routing_key"] for call in publish.call_args_list] == [
        "dm.user.alice",
        "dm.user.bob",
    ]

    registry = ConnectionRegistry(max_subscriptions=1, bindings=AsyncMock())
    alice, bob, carol = AsyncMock(), AsyncMock(), AsyncMock()
    await registry.add(alice, "alice", uuid4())
    await registry.add(bob, "bob", uuid4())
    await registry.add(carol, "carol", uuid4())
    audience_consumer = MessageEventConsumer(
        broker, exchange, RabbitQueue("test"), lambda: registry
    )
    for call in publish.call_args_list:
        received = delivery(call.kwargs["routing_key"])
        await audience_consumer.process(json.dumps(call.args[0]).encode(), received)
        received.ack.assert_awaited_once()

    expected = {"type": "call-refresh", "callId": str(CALL_ID)}
    alice.send_json.assert_awaited_once_with(expected)
    bob.send_json.assert_awaited_once_with(expected)
    carol.send_json.assert_not_awaited()


async def test_a_call_with_the_same_user_on_both_sides_is_notified_once() -> None:
    publisher = AsyncMock()
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    event = {**EVENT, "payload": {**EVENT["payload"], "callee": "alice"}}

    await consumer.process(QUEUE, json.dumps(event).encode(), delivery(ROUTE))

    publisher.publish_to_user.assert_awaited_once()


@pytest.mark.parametrize(
    "payload",
    [
        {"callId": "not-a-uuid", "caller": "alice", "callee": "bob"},
        {"callId": str(CALL_ID), "caller": "Not Valid", "callee": "bob"},
        {"callId": str(CALL_ID), "caller": "alice"},
    ],
)
async def test_invalid_call_update_is_acknowledged_without_publishing(payload) -> None:
    publisher = AsyncMock()
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    incoming = delivery(ROUTE)

    await consumer.process(QUEUE, json.dumps({**EVENT, "payload": payload}).encode(), incoming)

    incoming.ack.assert_awaited_once()
    publisher.publish_to_user.assert_not_awaited()


def test_call_refresh_cannot_target_a_channel_or_a_server() -> None:
    frame = {"type": "call-refresh", "callId": str(CALL_ID)}
    for audience in (
        {"type": "channel", "channelId": str(CALL_ID)},
        {"type": "server", "serverId": str(CALL_ID)},
    ):
        with pytest.raises(ValidationError):
            AudienceNotice.model_validate(
                {"eventId": str(EVENT_ID), "audience": audience, "frame": frame}
            )
