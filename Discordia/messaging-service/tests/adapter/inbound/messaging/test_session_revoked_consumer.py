"""Tests del consumidor de revocaciones de sesión."""

import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker

from app.adapter.inbound.messaging.session_revoked import SessionRevocationConsumer
from app.adapter.messaging.topology import instance_event_queue, session_revoked_exchange

SESSION_ID = UUID("11111111-1111-4111-8111-111111111111")


class FakeRegistry:
    def __init__(self, *, error: Exception | None = None) -> None:
        self._error = error
        self.sessions: list[UUID] = []

    async def revoke_session(self, session_id: UUID) -> int:
        if self._error is not None:
            raise self._error
        self.sessions.append(session_id)
        return 1


def _event(**overrides: object) -> dict[str, object]:
    payload: dict[str, object] = {
        "event_id": str(uuid4()),
        "session_id": str(SESSION_ID),
        "occurred_at": "2026-11-16T12:00:00Z",
    }
    payload.update(overrides)
    return payload


def _consumer(registry: FakeRegistry) -> SessionRevocationConsumer:
    return SessionRevocationConsumer(
        RabbitBroker(),
        session_revoked_exchange("auth.session.revoked.test"),
        instance_event_queue("session-revoked"),
        lambda: registry,  # type: ignore[arg-type]
    )


def _message() -> SimpleNamespace:
    return SimpleNamespace(ack=AsyncMock(), nack=AsyncMock())


@pytest.mark.asyncio
async def test_closes_the_sockets_of_the_revoked_session() -> None:
    registry = FakeRegistry()
    message = _message()

    await _consumer(registry).process(json.dumps(_event()).encode(), message)  # type: ignore[arg-type]

    assert registry.sessions == [SESSION_ID]
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_discards_an_invalid_contract_without_closing_sockets() -> None:
    registry = FakeRegistry()
    message = _message()

    await _consumer(registry).process(b"{not-json", message)  # type: ignore[arg-type]

    assert registry.sessions == []
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_discards_an_event_with_unexpected_fields() -> None:
    registry = FakeRegistry()
    message = _message()

    await _consumer(registry).process(  # type: ignore[arg-type]
        json.dumps(_event(unexpected="x")).encode(),
        message,
    )

    assert registry.sessions == []
    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_requeues_when_closing_fails() -> None:
    registry = FakeRegistry(error=ConnectionError("registry caído"))
    message = _message()

    await _consumer(registry).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    assert registry.sessions == []
    message.nack.assert_awaited_once_with(requeue=True)
    message.ack.assert_not_awaited()


@pytest.mark.asyncio
async def test_duplicate_events_are_harmless() -> None:
    registry = FakeRegistry()
    consumer = _consumer(registry)

    for _ in range(2):
        message = _message()
        await consumer.process(json.dumps(_event()).encode(), message)  # type: ignore[arg-type]
        message.ack.assert_awaited_once()

    assert registry.sessions == [SESSION_ID, SESSION_ID]
