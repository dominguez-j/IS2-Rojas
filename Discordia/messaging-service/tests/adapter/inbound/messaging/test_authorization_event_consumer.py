"""Tests del consumidor de avisos de autorización."""

import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker

from app.adapter.inbound.messaging.authorization_events import (
    AuthorizationEventConsumer,
    ServerAccessRevocationConsumer,
)
from app.adapter.messaging.topology import (
    authorization_changed_queue,
    instance_event_queue,
    server_events_exchange,
)

EXCHANGE_NAME = "server.events.test"
QUEUE_NAME = "authorization-changed-test"
ROUTING_KEY = "server.authorization.changed.v1"
SERVER_ID = UUID("22222222-2222-4222-8222-222222222222")
CHANNEL_ID = UUID("11111111-1111-4111-8111-111111111111")


class FakeCache:
    def __init__(self, *, error: Exception | None = None) -> None:
        self._error = error
        self.channels: list[UUID] = []
        self.users: list[str] = []

    async def invalidate_channel(self, channel_id: UUID) -> None:
        if self._error is not None:
            raise self._error
        self.channels.append(channel_id)

    async def invalidate_user(self, username: str) -> None:
        if self._error is not None:
            raise self._error
        self.users.append(username)


def _event(**overrides: object) -> dict[str, object]:
    payload: dict[str, object] = {
        "eventId": str(uuid4()),
        "type": "server.authorization.changed",
        "version": 1,
        "occurredAt": "2026-11-11T12:00:00Z",
        "serverId": str(SERVER_ID),
        "channelIds": [str(CHANNEL_ID)],
        "usernames": ["lucia"],
        "reason": "role_assigned",
    }
    payload.update(overrides)
    return payload


def _consumer(cache: FakeCache | None) -> AuthorizationEventConsumer:
    return AuthorizationEventConsumer(
        RabbitBroker(),
        server_events_exchange(EXCHANGE_NAME),
        authorization_changed_queue(QUEUE_NAME, ROUTING_KEY),
        lambda: cache,
    )


def _message() -> SimpleNamespace:
    return SimpleNamespace(message_id="m-1", ack=AsyncMock(), nack=AsyncMock())


@pytest.mark.asyncio
async def test_invalidates_the_channels_and_users_of_the_event() -> None:
    cache = FakeCache()
    other_channel = uuid4()
    message = _message()

    await _consumer(cache).process(
        json.dumps(
            _event(
                channelIds=[str(CHANNEL_ID), str(other_channel)],
                usernames=["lucia"],
            )
        ).encode(),
        message,  # type: ignore[arg-type]
    )

    assert cache.channels == [CHANNEL_ID, other_channel]
    assert cache.users == ["lucia"]
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_accepts_an_event_without_coordinates() -> None:
    cache = FakeCache()
    message = _message()

    await _consumer(cache).process(
        json.dumps(_event(channelIds=[], usernames=[])).encode(),
        message,  # type: ignore[arg-type]
    )

    assert cache.channels == []
    assert cache.users == []
    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_discards_an_invalid_contract_without_touching_the_cache() -> None:
    cache = FakeCache()
    message = _message()

    await _consumer(cache).process(b"{not-json", message)  # type: ignore[arg-type]

    assert cache.channels == []
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_acks_when_the_cache_is_disabled() -> None:
    message = _message()

    await _consumer(None).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_acks_when_redis_fails_and_relies_on_the_ttl() -> None:
    cache = FakeCache(error=ConnectionError("redis caído"))
    message = _message()

    await _consumer(cache).process(  # type: ignore[arg-type]
        json.dumps(_event()).encode(),
        message,
    )

    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


class FakeRegistry:
    def __init__(self, *, error: Exception | None = None) -> None:
        self._error = error
        self.revoked: list[tuple[str, UUID]] = []

    async def revoke_server_access(self, username: str, server_id: UUID) -> int:
        if self._error is not None:
            raise self._error
        self.revoked.append((username, server_id))
        return 1


def _revocation_consumer(registry: FakeRegistry) -> ServerAccessRevocationConsumer:
    return ServerAccessRevocationConsumer(
        RabbitBroker(),
        server_events_exchange(EXCHANGE_NAME),
        instance_event_queue("server-access", ROUTING_KEY),
        lambda: registry,  # type: ignore[arg-type,return-value]
    )


@pytest.mark.parametrize("reason", ["member_banned", "member_kicked", "member_left"])
@pytest.mark.asyncio
async def test_cuts_the_open_sockets_of_who_lost_the_membership(reason: str) -> None:
    registry = FakeRegistry()
    message = _message()

    await _revocation_consumer(registry).process(
        json.dumps(_event(channelIds=[], usernames=["lucia", "ana"], reason=reason)).encode(),
        message,  # type: ignore[arg-type]
    )

    assert registry.revoked == [("lucia", SERVER_ID), ("ana", SERVER_ID)]
    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_other_authorization_changes_do_not_cut_sockets() -> None:
    registry = FakeRegistry()
    message = _message()

    await _revocation_consumer(registry).process(
        json.dumps(_event(reason="role_assigned")).encode(),
        message,  # type: ignore[arg-type]
    )

    assert registry.revoked == []
    message.ack.assert_awaited_once()


@pytest.mark.asyncio
async def test_retries_the_revocation_when_the_registry_fails(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    monkeypatch.setattr("app.adapter.inbound.messaging.authorization_events.sleep", AsyncMock())
    message = _message()

    await _revocation_consumer(FakeRegistry(error=RuntimeError("boom"))).process(
        json.dumps(_event(reason="member_banned")).encode(),
        message,  # type: ignore[arg-type]
    )

    message.nack.assert_awaited_once_with(requeue=True)
    message.ack.assert_not_awaited()


def test_each_replica_declares_its_own_queue_for_the_revocation() -> None:
    first = instance_event_queue("server-access", ROUTING_KEY)
    second = instance_event_queue("server-access", ROUTING_KEY)

    assert first.name != second.name
    assert first.exclusive and first.auto_delete
    assert first.routing_key == ROUTING_KEY
