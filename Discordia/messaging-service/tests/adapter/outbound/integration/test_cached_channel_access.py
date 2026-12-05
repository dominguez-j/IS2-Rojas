"""Tests del decorador read-through de autorizaciones."""

import asyncio
from collections import defaultdict
from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

import pytest

from app.adapter.outbound.integration.cached_channel_access import CachedChannelAccess
from app.application.errors import (
    ChannelAccessUnavailableError,
    ChannelNotFoundError,
)
from app.application.model.channel_access import ChannelAccess
from app.application.model.channel_access_cache import (
    ChannelAccessCacheEntry,
    ChannelAccessCacheLookup,
)
from app.application.model.read_state import VisibleChannel
from tests.support import channel_access

TTL = 30.0
STALE = 300.0


class FakeClock:
    def __init__(self, now: datetime) -> None:
        self.now = now

    def __call__(self) -> datetime:
        return self.now


class FakeCache:
    def __init__(self) -> None:
        self.entries: dict[tuple[UUID, str], ChannelAccessCacheEntry] = {}
        self.channel_revisions: dict[UUID, int] = defaultdict(int)
        self.user_revisions: dict[str, int] = defaultdict(int)
        self.store_calls: list[tuple[UUID, str, ChannelAccessCacheEntry, float]] = []
        self.lookup_error: Exception | None = None
        self.store_error: Exception | None = None

    async def lookup(self, channel_id: UUID, username: str) -> ChannelAccessCacheLookup:
        if self.lookup_error is not None:
            raise self.lookup_error
        normalized = username.strip().lower()
        return ChannelAccessCacheLookup(
            entry=self.entries.get((channel_id, normalized)),
            channel_revision=self.channel_revisions[channel_id],
            user_revision=self.user_revisions[normalized],
        )

    async def store(
        self,
        channel_id: UUID,
        username: str,
        entry: ChannelAccessCacheEntry,
        *,
        retention_seconds: float,
    ) -> None:
        if self.store_error is not None:
            raise self.store_error
        self.entries[(channel_id, username.strip().lower())] = entry
        self.store_calls.append((channel_id, username, entry, retention_seconds))

    async def invalidate_channel(self, channel_id: UUID) -> None:
        self.channel_revisions[channel_id] += 1

    async def invalidate_user(self, username: str) -> None:
        self.user_revisions[username.strip().lower()] += 1

    async def close(self) -> None:
        pass


class FakeDelegate:
    def __init__(
        self,
        access: ChannelAccess | Exception,
        *,
        delay: float = 0.0,
        visible: list[VisibleChannel] | None = None,
    ) -> None:
        self._access = access
        self._delay = delay
        self._visible = visible or []
        self.calls: list[tuple[UUID, str]] = []

    async def authorize(self, channel_id: UUID, username: str) -> ChannelAccess:
        self.calls.append((channel_id, username))
        if self._delay:
            await asyncio.sleep(self._delay)
        if isinstance(self._access, Exception):
            raise self._access
        return self._access

    async def list_visible_channels(self, username: str) -> list[VisibleChannel]:
        return list(self._visible)


def _entry(
    access: ChannelAccess,
    *,
    now: datetime,
    channel_revision: int = 0,
    user_revision: int = 0,
    age_seconds: float = 0.0,
) -> ChannelAccessCacheEntry:
    return ChannelAccessCacheEntry(
        access=access,
        stored_at=now - timedelta(seconds=age_seconds),
        channel_revision=channel_revision,
        user_revision=user_revision,
    )


def _cached(
    delegate: FakeDelegate,
    cache: FakeCache,
    clock: FakeClock,
    *,
    ttl: float = TTL,
    stale: float = STALE,
) -> CachedChannelAccess:
    return CachedChannelAccess(
        delegate,
        cache,
        ttl_seconds=ttl,
        stale_if_error_seconds=stale,
        clock=clock,
    )


@pytest.mark.asyncio
async def test_returns_cached_access_on_hit() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now)
    delegate = FakeDelegate(access)

    result = await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert result is access
    assert delegate.calls == []


@pytest.mark.asyncio
async def test_calls_server_and_stores_on_miss() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    delegate = FakeDelegate(access)

    result = await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert result is access
    assert delegate.calls == [(access.channel_id, "lucia")]
    assert len(cache.store_calls) == 1
    _, _, stored, retention = cache.store_calls[0]
    assert stored.access is access
    assert retention == TTL + STALE


@pytest.mark.asyncio
async def test_refetches_when_entry_expired() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now, age_seconds=TTL + 1)
    delegate = FakeDelegate(access)

    await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert delegate.calls == [(access.channel_id, "lucia")]


@pytest.mark.asyncio
async def test_refetches_when_channel_revision_changes() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now, channel_revision=1)
    cache.channel_revisions[access.channel_id] = 2
    delegate = FakeDelegate(access)

    await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert delegate.calls == [(access.channel_id, "lucia")]


@pytest.mark.asyncio
async def test_refetches_when_user_revision_changes() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now, user_revision=1)
    cache.user_revisions["lucia"] = 2
    delegate = FakeDelegate(access)

    await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert delegate.calls == [(access.channel_id, "lucia")]


@pytest.mark.asyncio
async def test_serves_stale_when_server_is_unavailable() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now, age_seconds=TTL + 10)
    delegate = FakeDelegate(ChannelAccessUnavailableError("sin server"))

    result = await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert result is access


@pytest.mark.asyncio
async def test_does_not_serve_stale_beyond_the_window() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(
        access, now=now, age_seconds=TTL + STALE + 1
    )
    delegate = FakeDelegate(ChannelAccessUnavailableError("sin server"))

    with pytest.raises(ChannelAccessUnavailableError):
        await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")


@pytest.mark.asyncio
async def test_does_not_serve_stale_after_an_invalidation() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.entries[(access.channel_id, "lucia")] = _entry(access, now=now, age_seconds=TTL + 10)
    cache.channel_revisions[access.channel_id] = 1
    delegate = FakeDelegate(ChannelAccessUnavailableError("sin server"))

    with pytest.raises(ChannelAccessUnavailableError):
        await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")


@pytest.mark.asyncio
async def test_falls_back_to_server_when_cache_lookup_fails() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.lookup_error = ConnectionError("redis caído")
    delegate = FakeDelegate(access)

    result = await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert result is access
    assert delegate.calls == [(access.channel_id, "lucia")]
    assert cache.store_calls == []


@pytest.mark.asyncio
async def test_returns_access_when_cache_store_fails() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    cache.store_error = ConnectionError("redis caído")
    delegate = FakeDelegate(access)

    result = await _cached(delegate, cache, FakeClock(now)).authorize(access.channel_id, "lucia")

    assert result is access


@pytest.mark.asyncio
async def test_does_not_cache_a_missing_channel() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    cache = FakeCache()
    delegate = FakeDelegate(ChannelNotFoundError("no existe"))

    with pytest.raises(ChannelNotFoundError):
        await _cached(delegate, cache, FakeClock(now)).authorize(uuid4(), "lucia")

    assert cache.store_calls == []


@pytest.mark.asyncio
async def test_serializes_concurrent_misses_for_the_same_key() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    access = channel_access()
    cache = FakeCache()
    delegate = FakeDelegate(access, delay=0.02)
    service = _cached(delegate, cache, FakeClock(now))

    results = await asyncio.gather(
        *(service.authorize(access.channel_id, "lucia") for _ in range(10))
    )

    assert results == [access] * 10
    assert len(delegate.calls) == 1


@pytest.mark.asyncio
async def test_bounds_the_number_of_key_locks() -> None:
    now = datetime(2026, 11, 11, 12, 0, tzinfo=UTC)
    cache = FakeCache()
    delegate = FakeDelegate(channel_access())
    service = CachedChannelAccess(
        delegate,
        cache,
        ttl_seconds=TTL,
        stale_if_error_seconds=STALE,
        clock=FakeClock(now),
        max_locks=2,
    )

    for _ in range(5):
        await service.authorize(uuid4(), "lucia")

    assert len(service._locks) == 2


def test_rejects_a_non_positive_lock_limit() -> None:
    with pytest.raises(ValueError, match="max_locks"):
        CachedChannelAccess(
            FakeDelegate(channel_access()),
            FakeCache(),
            ttl_seconds=TTL,
            stale_if_error_seconds=STALE,
            max_locks=0,
        )


@pytest.mark.asyncio
async def test_delegates_visible_channels_without_caching() -> None:
    visible = [VisibleChannel(channel_id=uuid4(), server_id=uuid4())]
    cache = FakeCache()
    delegate = FakeDelegate(channel_access(), visible=visible)
    service = _cached(delegate, cache, FakeClock(datetime.now(UTC)))

    assert await service.list_visible_channels("lucia") == visible
    assert cache.store_calls == []
