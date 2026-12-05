from dataclasses import replace
from datetime import UTC, datetime
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue, TestRabbitBroker

from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.messaging.contract import (
    DmMessageCreatedEvent,
    DmMessageDeletedEvent,
    DmMessageUpdatedEvent,
    MentionCreatedEvent,
    MessageCreatedEvent,
    MessageDeletedEvent,
    MessageUpdatedEvent,
)
from app.adapter.messaging.topology import (
    dm_user_routing_key,
    mention_user_routing_key,
    message_events_exchange,
)
from app.application.model.mentions import MentionToken
from app.application.model.message import Message
from tests.support import stored_dm_message, stored_message

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
OTHER_CHANNEL_ID = UUID("8b1c2d3e-4f5a-4b6c-8d7e-9f0a1b2c3d4e")
EXCHANGE_NAME = "messaging.events.test"


class _Delivery:
    def __init__(self) -> None:
        self.delivered: list[Message] = []
        self.mentions: list[tuple[Message, str, UUID]] = []
        self.dms: list[tuple[Message, str]] = []
        self.dm_updated: list[tuple[Message, str]] = []
        self.dm_deleted: list[dict[str, object]] = []
        self.updated: list[Message] = []
        self.deleted: list[dict[str, object]] = []

    async def deliver(self, message: Message) -> None:
        self.delivered.append(message)

    async def deliver_mention(
        self, message: Message, target_username: str, server_id: UUID
    ) -> None:
        self.mentions.append((message, target_username, server_id))

    async def deliver_dm(self, message: Message, target_username: str) -> None:
        self.dms.append((message, target_username))

    async def deliver_dm_updated(self, message: Message, target_username: str) -> None:
        self.dm_updated.append((message, target_username))

    async def deliver_dm_deleted(
        self,
        *,
        conversation_id: UUID,
        message_id: UUID,
        seq: int,
        deleted_at: datetime,
        target_username: str,
    ) -> None:
        self.dm_deleted.append(
            {
                "conversationId": conversation_id,
                "messageId": message_id,
                "seq": seq,
                "deletedAt": deleted_at,
                "targetUsername": target_username,
            }
        )

    async def deliver_updated(self, message: Message) -> None:
        self.updated.append(message)

    async def deliver_deleted(
        self,
        *,
        channel_id: UUID,
        message_id: UUID,
        seq: int,
        change_seq: int | None,
        deleted_at: datetime,
    ) -> None:
        self.deleted.append(
            {
                "channelId": channel_id,
                "messageId": message_id,
                "seq": seq,
                "changeSeq": change_seq,
                "deletedAt": deleted_at,
            }
        )


class _FailingDelivery:
    async def deliver(self, message: Message) -> None:
        raise RuntimeError("socket down")

    async def deliver_mention(
        self, message: Message, target_username: str, server_id: UUID
    ) -> None:
        raise RuntimeError("socket down")

    async def deliver_dm(self, message: Message, target_username: str) -> None:
        raise RuntimeError("socket down")

    async def deliver_dm_updated(self, message: Message, target_username: str) -> None:
        raise RuntimeError("socket down")

    async def deliver_dm_deleted(
        self,
        *,
        conversation_id: UUID,
        message_id: UUID,
        seq: int,
        deleted_at: datetime,
        target_username: str,
    ) -> None:
        raise RuntimeError("socket down")

    async def deliver_updated(self, message: Message) -> None:
        raise RuntimeError("socket down")

    async def deliver_deleted(
        self,
        *,
        channel_id: UUID,
        message_id: UUID,
        seq: int,
        change_seq: int | None,
        deleted_at: datetime,
    ) -> None:
        raise RuntimeError("socket down")


def _event() -> MessageCreatedEvent:
    return MessageCreatedEvent.from_message(
        stored_message(seq=7, channel_id=CHANNEL_ID, author="lucia", content="hola"),
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 9, 12, 0, 5, tzinfo=UTC),
    )


def _consumer(
    delivery: object,
    *,
    broker: RabbitBroker | None = None,
) -> MessageEventConsumer:
    return MessageEventConsumer(
        broker or RabbitBroker(),
        message_events_exchange(EXCHANGE_NAME),
        RabbitQueue("consumer-test", exclusive=True, auto_delete=True, routing_key=str(CHANNEL_ID)),
        lambda: delivery,  # type: ignore[arg-type,return-value]
    )


@pytest.mark.asyncio
async def test_consumes_the_event_and_delivers_it_locally() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-test",
        exclusive=True,
        auto_delete=True,
        routing_key=str(CHANNEL_ID),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    event = _event()

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=str(CHANNEL_ID),
            content_type="application/json",
        )

    assert len(delivery.delivered) == 1
    delivered = delivery.delivered[0]
    assert delivered.id == event.message.id
    assert delivered.seq == event.message.seq
    assert delivered.scope_id == CHANNEL_ID
    assert delivered.author_username == "lucia"
    assert delivered.content == "hola"


@pytest.mark.asyncio
async def test_a_queue_only_receives_the_events_of_its_bound_channel() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue_a = RabbitQueue(
        "consumer-a",
        exclusive=True,
        auto_delete=True,
        routing_key=str(CHANNEL_ID),
    )
    queue_b = RabbitQueue(
        "consumer-b",
        exclusive=True,
        auto_delete=True,
        routing_key=str(OTHER_CHANNEL_ID),
    )
    delivery_a = _Delivery()
    delivery_b = _Delivery()
    MessageEventConsumer(broker, exchange, queue_a, lambda: delivery_a).register()
    MessageEventConsumer(broker, exchange, queue_b, lambda: delivery_b).register()
    event = _event()

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=str(CHANNEL_ID),
            content_type="application/json",
        )

    assert len(delivery_a.delivered) == 1
    assert delivery_b.delivered == []


@pytest.mark.asyncio
async def test_consumes_a_targeted_dm_event_and_delivers_it_to_the_target() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-dm-test",
        exclusive=True,
        auto_delete=True,
        routing_key=dm_user_routing_key("lucia"),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    conversation_id = uuid4()
    message = stored_dm_message(
        seq=3,
        conversation_id=conversation_id,
        author="lucia",
        content="hola mateo",
    )
    event = DmMessageCreatedEvent.from_message(
        message,
        ("lucia", "mateo"),
        target_username="lucia",
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 20, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=dm_user_routing_key("lucia"),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert len(delivery.dms) == 1
    delivered, target = delivery.dms[0]
    assert delivered.id == message.id
    assert delivered.seq == 3
    assert delivered.scope_type == "dm"
    assert delivered.scope_id == conversation_id
    assert delivered.author_username == "lucia"
    assert delivered.content == "hola mateo"
    assert target == "lucia"


@pytest.mark.asyncio
async def test_consumes_a_targeted_dm_update_and_delivers_it_to_the_target() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-dm-update-test",
        exclusive=True,
        auto_delete=True,
        routing_key=dm_user_routing_key("mateo"),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    conversation_id = uuid4()
    edited_at = datetime(2026, 10, 21, 12, 0, tzinfo=UTC)
    message = replace(
        stored_dm_message(
            seq=4,
            conversation_id=conversation_id,
            author="lucia",
            content="hola mateo, editado",
        ),
        edited_at=edited_at,
    )
    event = DmMessageUpdatedEvent.from_message(
        message,
        ("lucia", "mateo"),
        target_username="mateo",
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 21, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=dm_user_routing_key("mateo"),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert len(delivery.dm_updated) == 1
    delivered, target = delivery.dm_updated[0]
    assert delivered.id == message.id
    assert delivered.content == "hola mateo, editado"
    assert delivered.edited_at == edited_at
    assert target == "mateo"


@pytest.mark.asyncio
async def test_consumes_a_targeted_dm_delete_and_delivers_the_tombstone() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-dm-delete-test",
        exclusive=True,
        auto_delete=True,
        routing_key=dm_user_routing_key("mateo"),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    conversation_id = uuid4()
    deleted_at = datetime(2026, 10, 22, 12, 0, tzinfo=UTC)
    message = stored_dm_message(
        seq=5,
        conversation_id=conversation_id,
        author="lucia",
        deleted_at=deleted_at,
    )
    event = DmMessageDeletedEvent.from_message(
        message,
        ("lucia", "mateo"),
        target_username="mateo",
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 22, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=dm_user_routing_key("mateo"),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert delivery.dm_deleted == [
        {
            "conversationId": conversation_id,
            "messageId": message.id,
            "seq": 5,
            "deletedAt": deleted_at,
            "targetUsername": "mateo",
        }
    ]


@pytest.mark.asyncio
async def test_consumes_the_deleted_event_and_delivers_the_tombstone() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-test",
        exclusive=True,
        auto_delete=True,
        routing_key=str(CHANNEL_ID),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    deleted_message = stored_message(
        seq=7,
        channel_id=CHANNEL_ID,
        author="lucia",
        deleted_at=datetime(2026, 10, 11, 12, 0, tzinfo=UTC),
    )
    event = MessageDeletedEvent.from_message(
        deleted_message,
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 11, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=str(CHANNEL_ID),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert delivery.deleted == [
        {
            "channelId": CHANNEL_ID,
            "messageId": deleted_message.id,
            "seq": 7,
            "changeSeq": deleted_message.change_seq,
            "deletedAt": deleted_message.deleted_at,
        }
    ]


@pytest.mark.asyncio
async def test_consumes_the_updated_event_and_delivers_the_edit() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-test",
        exclusive=True,
        auto_delete=True,
        routing_key=str(CHANNEL_ID),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    edited_at = datetime(2026, 10, 19, 12, 0, tzinfo=UTC)
    event = MessageUpdatedEvent.from_message(
        replace(
            stored_message(seq=7, channel_id=CHANNEL_ID, author="lucia", content="hola, che"),
            edited_at=edited_at,
        ),
        event_id=uuid4(),
        occurred_at=datetime(2026, 10, 19, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=str(CHANNEL_ID),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert len(delivery.updated) == 1
    updated = delivery.updated[0]
    assert updated.id == event.message.id
    assert updated.seq == 7
    assert updated.content == "hola, che"
    assert updated.edited_at == edited_at


@pytest.mark.asyncio
async def test_invalid_contract_is_acked_and_discarded() -> None:
    delivery = _Delivery()
    message = SimpleNamespace(message_id="m-1", ack=AsyncMock())

    await _consumer(delivery).process(b"{not-json", message)  # type: ignore[arg-type]

    message.ack.assert_awaited_once()
    assert delivery.delivered == []


@pytest.mark.asyncio
async def test_delivery_failure_still_acks() -> None:
    message = SimpleNamespace(message_id="m-2", ack=AsyncMock())

    await _consumer(_FailingDelivery()).process(
        _event().model_dump_json(by_alias=True).encode(),
        message,  # type: ignore[arg-type]
    )

    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_consumes_a_mention_event_and_delivers_it_to_the_target() -> None:
    broker = RabbitBroker()
    exchange = message_events_exchange(EXCHANGE_NAME)
    queue = RabbitQueue(
        "consumer-mention-test",
        exclusive=True,
        auto_delete=True,
        routing_key=mention_user_routing_key("mateo"),
    )
    delivery = _Delivery()
    MessageEventConsumer(broker, exchange, queue, lambda: delivery).register()
    server_id = uuid4()
    message = replace(
        stored_message(
            seq=8,
            channel_id=CHANNEL_ID,
            author="lucia",
            content="hola @mateo",
        ),
        mentions=(MentionToken(kind="user", target="mateo"),),
    )
    event = MentionCreatedEvent.from_message(
        message,
        target_username="mateo",
        server_id=server_id,
        event_id=uuid4(),
        occurred_at=datetime(2026, 11, 12, 12, 0, 5, tzinfo=UTC),
    )

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            event.model_dump(by_alias=True, mode="json"),
            exchange=exchange,
            routing_key=mention_user_routing_key("mateo"),
            content_type="application/json",
        )

    assert delivery.delivered == []
    assert len(delivery.mentions) == 1
    delivered, target, delivered_server = delivery.mentions[0]
    assert delivered.id == message.id
    assert delivered.mentions == (MentionToken(kind="user", target="mateo"),)
    assert target == "mateo"
    assert delivered_server == server_id
