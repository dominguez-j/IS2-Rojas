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

QUEUE = "messaging.realtime.voice.rooms"
ROUTE = "voice.rooms.participants-changed.v1"
EVENT_ID = UUID("7c1b2a3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
SERVER_ID = UUID("00000000-0000-0000-0000-000000000001")
OTHER_SERVER_ID = UUID("00000000-0000-0000-0000-000000000009")
CHANNEL_ID = UUID("00000000-0000-0000-0000-000000000002")
EVENT = {
    "eventId": str(EVENT_ID),
    "source": "voice",
    "type": "participants-changed",
    "version": 1,
    "payload": {"serverId": str(SERVER_ID), "channelId": str(CHANNEL_ID)},
}


def delivery(routing_key: str) -> SimpleNamespace:
    return SimpleNamespace(
        raw_message=SimpleNamespace(routing_key=routing_key),
        message_id=str(EVENT_ID),
        ack=AsyncMock(),
    )


def test_voice_rooms_group_has_its_own_queue() -> None:
    (group,) = build_notification_registry().select_groups(["voice.rooms"])

    assert group.queue == QUEUE
    assert group.bindings == ("voice.rooms.*.v1",)


async def test_participants_change_reaches_only_sockets_watching_that_server() -> None:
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
    publish.assert_awaited_once()
    assert publish.call_args.kwargs["routing_key"] == f"server.{SERVER_ID}"

    registry = ConnectionRegistry(
        max_subscriptions=1, bindings=AsyncMock(), server_watch_bindings=AsyncMock()
    )
    watching, elsewhere, idle = AsyncMock(), AsyncMock(), AsyncMock()
    for socket, username in ((watching, "ana"), (elsewhere, "bob"), (idle, "carol")):
        await registry.add(socket, username, uuid4())
    await registry.set_server_watch(watching, SERVER_ID, AsyncMock())
    await registry.set_server_watch(elsewhere, OTHER_SERVER_ID, AsyncMock())
    audience_consumer = MessageEventConsumer(
        broker, exchange, RabbitQueue("test"), lambda: registry
    )
    received = delivery(f"server.{SERVER_ID}")
    await audience_consumer.process(json.dumps(publish.call_args.args[0]).encode(), received)

    received.ack.assert_awaited_once()
    watching.send_json.assert_awaited_once_with(
        {
            "type": "voice-participants-refresh",
            "serverId": str(SERVER_ID),
            "channelId": str(CHANNEL_ID),
        }
    )
    elsewhere.send_json.assert_not_awaited()
    idle.send_json.assert_not_awaited()


@pytest.mark.parametrize(
    "payload",
    [
        {"serverId": "not-a-uuid", "channelId": str(CHANNEL_ID)},
        {"serverId": str(SERVER_ID)},
    ],
)
async def test_invalid_participants_change_is_acknowledged_without_publishing(payload) -> None:
    publisher = AsyncMock()
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    incoming = delivery(ROUTE)

    await consumer.process(QUEUE, json.dumps({**EVENT, "payload": payload}).encode(), incoming)

    incoming.ack.assert_awaited_once()
    publisher.publish_to_server.assert_not_awaited()


@pytest.mark.parametrize(
    "audience",
    [
        {"type": "server", "serverId": str(OTHER_SERVER_ID)},
        {"type": "user", "username": "ana"},
        {"type": "channel", "channelId": str(CHANNEL_ID)},
    ],
)
def test_participants_refresh_only_targets_the_server_of_the_channel(audience) -> None:
    frame = {
        "type": "voice-participants-refresh",
        "serverId": str(SERVER_ID),
        "channelId": str(CHANNEL_ID),
    }
    with pytest.raises(ValidationError):
        AudienceNotice.model_validate(
            {"eventId": str(EVENT_ID), "audience": audience, "frame": frame}
        )
