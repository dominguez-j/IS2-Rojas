import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, TestRabbitBroker

from app.adapter.inbound.messaging.channel_events import ChannelEventConsumer
from app.adapter.messaging.topology import channel_deleted_queue, server_events_exchange

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
EXCHANGE_NAME = "server.events.test"
QUEUE_NAME = "channel-deleted-test"
ROUTING_KEY = "channel.deleted.v1"


class _Purge:
    def __init__(self, *, result: int = 3, error: Exception | None = None) -> None:
        self._result = result
        self._error = error
        self.channels: list[UUID] = []

    async def execute(self, channel_id: UUID) -> int:
        self.channels.append(channel_id)
        if self._error is not None:
            raise self._error
        return self._result


class _Cache:
    def __init__(self, *, error: Exception | None = None) -> None:
        self._error = error
        self.channels: list[UUID] = []

    async def invalidate_channel(self, channel_id: UUID) -> None:
        self.channels.append(channel_id)
        if self._error is not None:
            raise self._error


def _event() -> dict[str, str]:
    return {
        "eventId": str(uuid4()),
        "type": "channel.deleted",
        "channelId": str(CHANNEL_ID),
        "serverId": str(uuid4()),
        "occurredAt": "2026-10-13T12:00:00Z",
        "deletedBy": "mateo",
    }


def _consumer(
    purge: object,
    *,
    broker: RabbitBroker | None = None,
    cache: _Cache | None = None,
) -> ChannelEventConsumer:
    return ChannelEventConsumer(
        broker or RabbitBroker(),
        server_events_exchange(EXCHANGE_NAME),
        channel_deleted_queue(QUEUE_NAME, ROUTING_KEY),
        lambda: purge,  # type: ignore[arg-type,return-value]
        (lambda: cache) if cache is not None else None,
    )


@pytest.mark.asyncio
async def test_consumes_channel_deleted_and_purges_its_messages() -> None:
    broker = RabbitBroker()
    exchange = server_events_exchange(EXCHANGE_NAME)
    queue = channel_deleted_queue(QUEUE_NAME, ROUTING_KEY)
    purge = _Purge()
    ChannelEventConsumer(broker, exchange, queue, lambda: purge).register()

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            _event(),
            exchange=exchange,
            routing_key=ROUTING_KEY,
            content_type="application/json",
        )

    assert purge.channels == [CHANNEL_ID]


@pytest.mark.asyncio
async def test_event_without_optional_fields_is_still_valid() -> None:
    purge = _Purge()
    message = SimpleNamespace(message_id="m-1", ack=AsyncMock(), nack=AsyncMock())
    event = {
        "eventId": str(uuid4()),
        "type": "channel.deleted",
        "channelId": str(CHANNEL_ID),
    }

    await _consumer(purge).process(json.dumps(event).encode(), message)  # type: ignore[arg-type]

    assert purge.channels == [CHANNEL_ID]
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_invalid_contract_is_acked_and_discarded() -> None:
    purge = _Purge()
    message = SimpleNamespace(message_id="m-2", ack=AsyncMock(), nack=AsyncMock())

    await _consumer(purge).process(b"{not-json", message)  # type: ignore[arg-type]

    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()
    assert purge.channels == []


@pytest.mark.asyncio
async def test_purge_failure_is_requeued_without_ack() -> None:
    purge = _Purge(error=RuntimeError("database down"))
    message = SimpleNamespace(message_id="m-3", ack=AsyncMock(), nack=AsyncMock())

    await _consumer(purge).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    message.nack.assert_awaited_once_with(requeue=True)
    message.ack.assert_not_awaited()


@pytest.mark.asyncio
async def test_invalidates_the_cached_authorization_of_the_deleted_channel() -> None:
    purge = _Purge()
    cache = _Cache()
    message = SimpleNamespace(message_id="m-4", ack=AsyncMock(), nack=AsyncMock())

    await _consumer(purge, cache=cache).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    assert cache.channels == [CHANNEL_ID]
    assert purge.channels == [CHANNEL_ID]
    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_purges_even_when_cache_invalidation_fails() -> None:
    purge = _Purge()
    cache = _Cache(error=ConnectionError("redis caído"))
    message = SimpleNamespace(message_id="m-5", ack=AsyncMock(), nack=AsyncMock())

    await _consumer(purge, cache=cache).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    assert cache.channels == [CHANNEL_ID]
    assert purge.channels == [CHANNEL_ID]
    message.ack.assert_awaited_once()
