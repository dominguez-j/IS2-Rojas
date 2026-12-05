"""Tests del adaptador Redis del estado de actividad."""

import pytest

from app.adapter.outbound.persistence.redis_presence_store import RedisPresenceStore


class FakeRedis:
    def __init__(self) -> None:
        self.zsets: dict[str, dict[str, float]] = {}
        self.values: dict[str, str] = {}
        self.closed = False

    async def zadd(self, name: str, mapping: dict[str, float]) -> int:
        self.zsets.setdefault(name, {}).update(mapping)
        return len(mapping)

    async def zrem(self, name: str, *values: str) -> int:
        zset = self.zsets.get(name, {})
        return sum(1 for value in values if zset.pop(value, None) is not None)

    async def zremrangebyscore(self, name: str, min, max) -> int:
        zset = self.zsets.get(name, {})
        removed = [m for m, s in zset.items() if s <= float(max)]
        for member in removed:
            del zset[member]
        return len(removed)

    async def zcard(self, name: str) -> int:
        return len(self.zsets.get(name, {}))

    async def zrangebyscore(self, name: str, min, max, start: int, num: int) -> list[str]:
        members = sorted((s, m) for m, s in self.zsets.get(name, {}).items() if s <= float(max))
        return [m for _, m in members][start : start + num]

    async def mget(self, keys: list[str]) -> list[str | None]:
        return [self.values.get(key) for key in keys]

    async def set(self, name: str, value: str, get: bool = False):
        previous = self.values.get(name)
        self.values[name] = value
        return previous if get else True

    async def aclose(self) -> None:
        self.closed = True


@pytest.mark.asyncio
async def test_tracks_live_connections_and_drops_expired_ones() -> None:
    redis = FakeRedis()
    store = RedisPresenceStore(redis, key_prefix="messaging:presence:")

    await store.add_connection(" Ana ", "c1", 100)
    await store.refresh_connections([("ana", "c2")], 200)
    assert await store.connected(["ana", "bruno"], 150) == {"ana": True, "bruno": False}
    assert "messaging:presence:connections:ana" in redis.zsets

    await store.remove_connection("ana", "c2")
    assert await store.connected(["ana"], 150) == {"ana": False}


@pytest.mark.asyncio
async def test_keeps_chosen_states_and_ignores_unknown_values() -> None:
    redis = FakeRedis()
    store = RedisPresenceStore(redis, key_prefix="messaging:presence")

    await store.save_chosen_state("ana", "DO_NOT_DISTURB")
    redis.values["messaging:presence:chosen:bruno"] = "SOMETHING"

    assert await store.chosen_states(["ana", "bruno", "carla"]) == {
        "ana": "DO_NOT_DISTURB",
        "bruno": None,
        "carla": None,
    }
    assert await store.chosen_states([]) == {}


@pytest.mark.asyncio
async def test_swaps_the_published_status_and_claims_due_checks_once() -> None:
    redis = FakeRedis()
    store = RedisPresenceStore(redis, key_prefix="messaging:presence")

    assert await store.swap_published("ana", "online") is None
    assert await store.swap_published("ana", "idle") == "online"

    await store.schedule_check("ana", 10)
    await store.schedule_check("bruno", 50)
    assert await store.due_checks(20, 10) == ["ana"]
    assert await store.due_checks(20, 10) == []

    await store.close()
    assert redis.closed
