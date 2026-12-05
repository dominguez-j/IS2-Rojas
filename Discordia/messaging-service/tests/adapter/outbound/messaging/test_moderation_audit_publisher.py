from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue, TestRabbitBroker

from app.adapter.messaging.topology import moderation_events_exchange
from app.adapter.outbound.messaging.moderation_audit_publisher import (
    RabbitModerationAuditPublisher,
)
from app.application.model.message import SCOPE_CHANNEL, Message

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
SERVER_ID = UUID("5a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")


def _deleted_message() -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=CHANNEL_ID,
        author_username="lucia",
        content="hola",
        created_at=datetime(2026, 10, 9, 12, 0, tzinfo=UTC),
        seq=7,
        deleted_at=datetime(2026, 10, 9, 12, 1, tzinfo=UTC),
        deleted_by="mateo",
        nonce=uuid4(),
    )


@pytest.mark.asyncio
async def test_publishes_the_moderation_audit_event() -> None:
    broker = RabbitBroker()
    exchange = moderation_events_exchange("messaging.moderation.events.test")
    received: list[dict[str, object]] = []

    @broker.subscriber(
        RabbitQueue(
            "moderation-audit-test",
            exclusive=True,
            auto_delete=True,
            routing_key="message.deleted",
        ),
        exchange,
    )
    async def collect(payload: dict[str, object]) -> None:
        received.append(payload)

    publisher = RabbitModerationAuditPublisher(broker, exchange)
    message = _deleted_message()

    async with TestRabbitBroker(broker):
        await publisher.message_deleted(message, server_id=SERVER_ID)

    assert len(received) == 1
    event = received[0]
    assert event == {
        "eventId": event["eventId"],
        "type": "moderation.message_deleted",
        "serverId": str(SERVER_ID),
        "channelId": str(CHANNEL_ID),
        "messageId": str(message.id),
        "deletedBy": "mateo",
        "occurredAt": "2026-10-09T12:01:00Z",
    }
    assert event["eventId"]


@pytest.mark.asyncio
async def test_broker_failure_does_not_raise() -> None:
    class _FailingBroker:
        async def publish(self, *args: object, **kwargs: object) -> None:
            raise RuntimeError("broker down")

    publisher = RabbitModerationAuditPublisher(
        _FailingBroker(),  # type: ignore[arg-type]
        moderation_events_exchange("messaging.moderation.events.test"),
    )

    await publisher.message_deleted(_deleted_message(), server_id=SERVER_ID)
