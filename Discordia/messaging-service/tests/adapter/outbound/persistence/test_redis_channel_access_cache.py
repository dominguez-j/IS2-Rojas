"""Tests del adaptador Redis de la caché de autorización."""

from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.adapter.outbound.persistence.redis_channel_access_cache import (
    RedisChannelAccessCache,
)
from app.application.model.channel_access_cache import ChannelAccessCacheEntry
from tests.support import channel_access


class FakeRedis:
    def __init__(self) -> None:
        self.values: dict[str, str] = {}
        self.expirations: dict[str, int | None] = {}
        self.closed = False

    async def mget(self, keys: list[str]) -> list[str | None]:
        return [self.values.get(key) for key in keys]

    async def set(self, name: str, value: str, ex: int | None = None) -> bool:
        self.values[name] = value
        self.expirations[name] = ex
        return True

    async def incr(self, name: str) -> int:
        current = int(self.values.get(name, "0"))
        self.values[name] = str(current + 1)
        return current + 1

    async def expire(self, name: str, time: int) -> bool:
        self.expirations[name] = time
        return True

    async def aclose(self) -> None:
        self.closed = True


def _entry() -> ChannelAccessCacheEntry:
    return ChannelAccessCacheEntry(
        access=channel_access(blocked_words=frozenset({"spam", "insulto"})),
        stored_at=datetime(2026, 11, 11, 12, 0, tzinfo=UTC),
        channel_revision=3,
        user_revision=7,
    )


@pytest.mark.asyncio
async def test_round_trips_an_entry_and_its_revisions() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    entry = _entry()

    await cache.store(entry.access.channel_id, "lucia", entry, retention_seconds=330.0)
    redis.values[f"messaging:auth:revision:channel:{entry.access.channel_id}"] = "3"
    redis.values["messaging:auth:revision:user:lucia"] = "7"
    lookup = await cache.lookup(entry.access.channel_id, "lucia")

    assert lookup.entry is not None
    assert lookup.entry.access == entry.access
    assert lookup.entry.stored_at == entry.stored_at
    assert lookup.entry.channel_revision == 3
    assert lookup.entry.user_revision == 7
    assert lookup.channel_revision == 3
    assert lookup.user_revision == 7


@pytest.mark.asyncio
async def test_uses_the_configured_retention_and_key_prefix() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    entry = _entry()

    await cache.store(entry.access.channel_id, "lucia", entry, retention_seconds=330.4)

    key = f"messaging:auth:channel:{entry.access.channel_id}:lucia"
    assert key in redis.values
    assert redis.expirations[key] == 330


@pytest.mark.asyncio
async def test_lookup_returns_empty_when_the_entry_does_not_exist() -> None:
    cache = RedisChannelAccessCache(FakeRedis(), key_prefix="messaging:auth")

    lookup = await cache.lookup(uuid4(), "lucia")

    assert lookup.entry is None
    assert lookup.channel_revision == 0
    assert lookup.user_revision == 0


@pytest.mark.asyncio
async def test_invalidations_increment_independent_revisions() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    channel_id = uuid4()

    await cache.invalidate_channel(channel_id)
    await cache.invalidate_channel(channel_id)
    await cache.invalidate_user("Lucia")

    lookup = await cache.lookup(channel_id, "lucia")

    assert lookup.channel_revision == 2
    assert lookup.user_revision == 1


@pytest.mark.asyncio
async def test_invalidations_expire_their_revision_keys() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(
        redis,
        key_prefix="messaging:auth",
        revision_ttl_seconds=3600,
    )
    channel_id = uuid4()

    await cache.invalidate_channel(channel_id)
    await cache.invalidate_user("Lucia")

    assert redis.expirations[f"messaging:auth:revision:channel:{channel_id}"] == 3600
    assert redis.expirations["messaging:auth:revision:user:lucia"] == 3600


@pytest.mark.asyncio
async def test_normalizes_the_username_in_cache_keys() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    entry = _entry()

    await cache.store(entry.access.channel_id, "Lucia", entry, retention_seconds=30)
    lookup = await cache.lookup(entry.access.channel_id, "  LUCIA ")

    assert lookup.entry is not None
    assert lookup.entry.access == entry.access


@pytest.mark.asyncio
async def test_discards_a_malformed_entry() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    channel_id = uuid4()
    redis.values[f"messaging:auth:channel:{channel_id}:lucia"] = "{not-json"

    lookup = await cache.lookup(channel_id, "lucia")

    assert lookup.entry is None


@pytest.mark.asyncio
async def test_discards_an_entry_for_another_channel() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    entry = _entry()
    another_channel = uuid4()

    await cache.store(another_channel, "lucia", entry, retention_seconds=30)
    lookup = await cache.lookup(another_channel, "lucia")

    assert lookup.entry is None


@pytest.mark.asyncio
async def test_closes_the_underlying_client() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")

    await cache.close()

    assert redis.closed is True


@pytest.mark.asyncio
async def test_revision_values_default_to_zero_when_malformed() -> None:
    redis = FakeRedis()
    cache = RedisChannelAccessCache(redis, key_prefix="messaging:auth")
    channel_id = uuid4()
    redis.values[f"messaging:auth:revision:channel:{channel_id}"] = "no-es-numero"
    redis.values["messaging:auth:revision:user:lucia"] = "tampoco"

    lookup = await cache.lookup(channel_id, "lucia")

    assert lookup.channel_revision == 0
    assert lookup.user_revision == 0


def test_from_url_builds_a_client() -> None:
    cache = RedisChannelAccessCache.from_url(
        "redis://localhost:6379/0", key_prefix="messaging:auth"
    )

    assert isinstance(cache, RedisChannelAccessCache)


def test_rejects_a_non_positive_revision_ttl() -> None:
    with pytest.raises(ValueError, match="revision_ttl_seconds"):
        RedisChannelAccessCache(FakeRedis(), key_prefix="messaging:auth", revision_ttl_seconds=0)
