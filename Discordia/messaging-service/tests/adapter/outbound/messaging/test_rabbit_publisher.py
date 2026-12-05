from dataclasses import replace
from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue, TestRabbitBroker

from app.adapter.messaging.topology import (
    dm_user_routing_key,
    mention_user_routing_key,
    message_events_exchange,
)
from app.adapter.outbound.messaging.rabbit_publisher import (
    RabbitMessageEventPublisher,
)
from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM, Message

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
EXCHANGE_NAME = "messaging.events.test"


def _message(seq: int = 7, *, deleted: bool = False) -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=CHANNEL_ID,
        author_username="lucia",
        content="hola",
        created_at=datetime(2026, 10, 9, 12, 0, tzinfo=UTC),
        seq=seq,
        deleted_at=datetime(2026, 10, 9, 12, 1, tzinfo=UTC) if deleted else None,
        deleted_by="lucia" if deleted else None,
        nonce=uuid4(),
    )


def _dm_message(*, conversation_id: UUID | None = None) -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_DM,
        scope_id=conversation_id or uuid4(),
        author_username="lucia",
        content="hola mateo",
        created_at=datetime(2026, 10, 9, 12, 0, tzinfo=UTC),
        seq=7,
        nonce=uuid4(),
    )


class _FailingBroker:
    async def publish(self, *args: object, **kwargs: object) -> None:
        raise RuntimeError("broker down")


class _RecordingBroker:
    def __init__(self) -> None:
        self.calls: list[dict[str, object]] = []
        self.payloads: list[object] = []

    async def publish(self, *args: object, **kwargs: object) -> bool:
        self.calls.append(kwargs)
        self.payloads.append(args[0])
        return True


@pytest.mark.asyncio
async def test_publishes_the_documented_event() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    received: list[dict[str, object]] = []

    @broker.subscriber(
        RabbitQueue(
            "publisher-test",
            exclusive=True,
            auto_delete=True,
            routing_key=str(CHANNEL_ID),
        ),
        exchange,
    )
    async def collect(payload: dict[str, object]) -> None:
        received.append(payload)

    publisher = RabbitMessageEventPublisher(
        broker,
        exchange,
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = _message()

    async with TestRabbitBroker(broker):
        await publisher.message_created(message)

    assert len(received) == 1
    event = received[0]
    assert event["type"] == "message.created"
    assert event["scopeType"] == "channel"
    assert event["scopeId"] == str(CHANNEL_ID)
    assert event["seq"] == 7
    assert event["eventId"]
    assert event["occurredAt"] == "2026-10-09T12:00:05Z"
    assert event["message"] == {
        "id": str(message.id),
        "seq": 7,
        "channelId": str(CHANNEL_ID),
        "author": "lucia",
        "content": "hola",
        "createdAt": "2026-10-09T12:00:00Z",
        "editedAt": None,
        "mentions": [],
    }


@pytest.mark.asyncio
async def test_publishes_the_updated_message() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    received: list[dict[str, object]] = []

    @broker.subscriber(
        RabbitQueue(
            "publisher-updated-test",
            exclusive=True,
            auto_delete=True,
            routing_key=str(CHANNEL_ID),
        ),
        exchange,
    )
    async def collect(payload: dict[str, object]) -> None:
        received.append(payload)

    publisher = RabbitMessageEventPublisher(
        broker,
        exchange,
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = replace(
        _message(), content="hola, che", edited_at=datetime(2026, 10, 9, 12, 2, tzinfo=UTC)
    )

    async with TestRabbitBroker(broker):
        await publisher.message_updated(message)

    assert len(received) == 1
    event = received[0]
    assert event["type"] == "message.updated"
    assert event["seq"] == 7
    assert event["message"] == {
        "id": str(message.id),
        "seq": 7,
        "channelId": str(CHANNEL_ID),
        "author": "lucia",
        "content": "hola, che",
        "createdAt": "2026-10-09T12:00:00Z",
        "editedAt": "2026-10-09T12:02:00Z",
        "mentions": [],
    }


@pytest.mark.asyncio
async def test_publishes_the_deleted_tombstone() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    received: list[dict[str, object]] = []

    @broker.subscriber(
        RabbitQueue(
            "publisher-deleted-test",
            exclusive=True,
            auto_delete=True,
            routing_key=str(CHANNEL_ID),
        ),
        exchange,
    )
    async def collect(payload: dict[str, object]) -> None:
        received.append(payload)

    publisher = RabbitMessageEventPublisher(
        broker,
        exchange,
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = _message(deleted=True)

    async with TestRabbitBroker(broker):
        await publisher.message_deleted(message)

    assert len(received) == 1
    event = received[0]
    assert event == {
        "eventId": event["eventId"],
        "type": "message.deleted",
        "scopeType": "channel",
        "scopeId": str(CHANNEL_ID),
        "seq": 7,
        "occurredAt": "2026-10-09T12:00:05Z",
        "messageId": str(message.id),
        "deletedAt": "2026-10-09T12:01:00Z",
        "deletedBy": "lucia",
    }
    assert event["eventId"]


@pytest.mark.asyncio
async def test_publishes_with_the_channel_routing_key_without_mandatory_returns() -> None:
    broker = _RecordingBroker()
    publisher = RabbitMessageEventPublisher(
        broker,  # type: ignore[arg-type]
        message_events_exchange(EXCHANGE_NAME),
    )

    await publisher.message_created(_message())

    assert len(broker.calls) == 1
    assert broker.calls[0]["routing_key"] == str(CHANNEL_ID)
    assert broker.calls[0]["mandatory"] is False


@pytest.mark.asyncio
async def test_a_broker_failure_does_not_raise() -> None:
    publisher = RabbitMessageEventPublisher(
        _FailingBroker(),  # type: ignore[arg-type]
        message_events_exchange(EXCHANGE_NAME),
    )

    await publisher.message_created(_message())
    await publisher.message_updated(_message())
    await publisher.message_deleted(_message(deleted=True))


@pytest.mark.asyncio
async def test_publishes_one_targeted_dm_event_per_participant() -> None:
    broker = _RecordingBroker()
    publisher = RabbitMessageEventPublisher(
        broker,  # type: ignore[arg-type]
        message_events_exchange(EXCHANGE_NAME),
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = _dm_message()

    await publisher.dm_message_created(message, ("lucia", "mateo"))

    assert [call["routing_key"] for call in broker.calls] == [
        dm_user_routing_key("lucia"),
        dm_user_routing_key("mateo"),
    ]
    assert [payload["targetUsername"] for payload in broker.payloads] == ["lucia", "mateo"]
    assert all(call["mandatory"] is False for call in broker.calls)


@pytest.mark.asyncio
async def test_dm_events_are_routed_only_to_the_target_user_queue() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    lucia_events: list[dict[str, object]] = []
    mateo_events: list[dict[str, object]] = []
    nico_events: list[dict[str, object]] = []

    @broker.subscriber(
        RabbitQueue(
            "publisher-dm-lucia",
            exclusive=True,
            auto_delete=True,
            routing_key=dm_user_routing_key("lucia"),
        ),
        exchange,
    )
    async def collect_lucia(payload: dict[str, object]) -> None:
        lucia_events.append(payload)

    @broker.subscriber(
        RabbitQueue(
            "publisher-dm-mateo",
            exclusive=True,
            auto_delete=True,
            routing_key=dm_user_routing_key("mateo"),
        ),
        exchange,
    )
    async def collect_mateo(payload: dict[str, object]) -> None:
        mateo_events.append(payload)

    @broker.subscriber(
        RabbitQueue(
            "publisher-dm-nico",
            exclusive=True,
            auto_delete=True,
            routing_key=dm_user_routing_key("nico"),
        ),
        exchange,
    )
    async def collect_nico(payload: dict[str, object]) -> None:
        nico_events.append(payload)

    publisher = RabbitMessageEventPublisher(
        broker,
        exchange,
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = replace(_dm_message(), content="hola mateo")

    async with TestRabbitBroker(broker):
        await publisher.dm_message_created(message, ("lucia", "mateo"))

    assert len(lucia_events) == 1
    assert len(mateo_events) == 1
    assert nico_events == []
    assert lucia_events[0]["targetUsername"] == "lucia"
    assert mateo_events[0]["targetUsername"] == "mateo"
    assert lucia_events[0]["type"] == "dm.message.created"
    assert lucia_events[0]["scopeType"] == "dm"
    assert lucia_events[0]["conversationId"] == str(message.scope_id)
    assert lucia_events[0]["participants"] == ["lucia", "mateo"]


@pytest.mark.asyncio
async def test_publishes_one_targeted_dm_update_per_participant() -> None:
    broker = _RecordingBroker()
    publisher = RabbitMessageEventPublisher(
        broker,  # type: ignore[arg-type]
        message_events_exchange(EXCHANGE_NAME),
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = replace(
        _dm_message(),
        content="hola mateo, editado",
        edited_at=datetime(2026, 10, 9, 12, 1, tzinfo=UTC),
    )

    await publisher.dm_message_updated(message, ("lucia", "mateo"))

    assert [call["routing_key"] for call in broker.calls] == [
        dm_user_routing_key("lucia"),
        dm_user_routing_key("mateo"),
    ]
    assert [payload["targetUsername"] for payload in broker.payloads] == ["lucia", "mateo"]
    assert all(payload["type"] == "dm.message.updated" for payload in broker.payloads)
    assert all(
        payload["message"]["editedAt"] == "2026-10-09T12:01:00Z" for payload in broker.payloads
    )


@pytest.mark.asyncio
async def test_publishes_one_targeted_dm_delete_per_participant() -> None:
    broker = _RecordingBroker()
    publisher = RabbitMessageEventPublisher(
        broker,  # type: ignore[arg-type]
        message_events_exchange(EXCHANGE_NAME),
        clock=lambda: datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )
    message = replace(
        _dm_message(),
        deleted_at=datetime(2026, 10, 9, 12, 2, tzinfo=UTC),
        deleted_by="lucia",
    )

    await publisher.dm_message_deleted(message, ("lucia", "mateo"))

    assert [call["routing_key"] for call in broker.calls] == [
        dm_user_routing_key("lucia"),
        dm_user_routing_key("mateo"),
    ]
    assert [payload["targetUsername"] for payload in broker.payloads] == ["lucia", "mateo"]
    assert all(payload["type"] == "dm.message.deleted" for payload in broker.payloads)
    assert all(payload["messageId"] == str(message.id) for payload in broker.payloads)
    assert all(payload["deletedBy"] == "lucia" for payload in broker.payloads)


@pytest.mark.asyncio
async def test_publishes_a_targeted_mention_event() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    received: list[dict[str, object]] = []
    server_id = uuid4()

    @broker.subscriber(
        RabbitQueue(
            "publisher-mention-test",
            exclusive=True,
            auto_delete=True,
            routing_key=mention_user_routing_key("mateo"),
        ),
        exchange,
    )
    async def collect(payload: dict[str, object]) -> None:
        received.append(payload)

    publisher = RabbitMessageEventPublisher(
        broker,
        exchange,
        clock=lambda: datetime(2026, 11, 12, 12, 0, 5, tzinfo=UTC),
    )
    message = replace(
        _message(),
        content="hola @mateo",
        mentions=(MentionToken(kind="user", target="mateo"),),
    )

    async with TestRabbitBroker(broker):
        await publisher.mentions_created(message, ["mateo"], server_id=server_id)

    assert len(received) == 1
    event = received[0]
    assert event["type"] == "mention.created"
    assert event["targetUsername"] == "mateo"
    assert event["channelId"] == str(CHANNEL_ID)
    assert event["serverId"] == str(server_id)
    assert event["message"]["mentions"] == [{"kind": "user", "target": "mateo"}]
