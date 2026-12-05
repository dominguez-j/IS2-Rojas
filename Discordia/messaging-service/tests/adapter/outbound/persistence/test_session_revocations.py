"""Tests del almacén de sesiones revocadas."""

from uuid import uuid4

import pytest

from app.adapter.outbound.persistence.session_revocations import (
    RedisSessionRevocationStore,
)


class FakeRedis:
    def __init__(self) -> None:
        self.values: set[str] = set()
        self.mget_calls: list[list[str]] = []
        self.closed = False

    async def exists(self, name: str) -> int:
        return int(name in self.values)

    async def mget(self, keys: list[str]) -> list[str | None]:
        self.mget_calls.append(list(keys))
        return ["revoked" if key in self.values else None for key in keys]

    async def aclose(self) -> None:
        self.closed = True


def _key(session_id) -> str:
    return f"auth:revoked-session:{session_id}"


@pytest.mark.asyncio
async def test_checks_a_single_session() -> None:
    redis = FakeRedis()
    store = RedisSessionRevocationStore("redis://localhost", client=redis)
    revoked_id = uuid4()
    redis.values.add(_key(revoked_id))

    assert await store.is_revoked(revoked_id) is True
    assert await store.is_revoked(uuid4()) is False


@pytest.mark.asyncio
async def test_returns_only_the_revoked_sessions_of_the_batch() -> None:
    redis = FakeRedis()
    store = RedisSessionRevocationStore("redis://localhost", client=redis)
    revoked_id = uuid4()
    active_id = uuid4()
    redis.values.add(_key(revoked_id))

    assert await store.revoked_among([revoked_id, active_id]) == {revoked_id}
    assert redis.mget_calls == [[_key(revoked_id), _key(active_id)]]


@pytest.mark.asyncio
async def test_deduplicates_and_chunks_the_keys() -> None:
    redis = FakeRedis()
    store = RedisSessionRevocationStore("redis://localhost", client=redis)
    session_ids = [uuid4() for _ in range(5)]

    await store.revoked_among([*session_ids, session_ids[0]], chunk_size=2)

    assert [len(keys) for keys in redis.mget_calls] == [2, 2, 1]
    assert redis.mget_calls[0] == [_key(session_ids[0]), _key(session_ids[1])]


@pytest.mark.asyncio
async def test_an_empty_batch_does_not_query_redis() -> None:
    redis = FakeRedis()
    store = RedisSessionRevocationStore("redis://localhost", client=redis)

    assert await store.revoked_among([]) == set()
    assert redis.mget_calls == []


@pytest.mark.asyncio
async def test_rejects_a_non_positive_chunk_size() -> None:
    store = RedisSessionRevocationStore("redis://localhost", client=FakeRedis())

    with pytest.raises(ValueError, match="chunk_size"):
        await store.revoked_among([uuid4()], chunk_size=0)


@pytest.mark.asyncio
async def test_closes_the_client() -> None:
    redis = FakeRedis()
    store = RedisSessionRevocationStore("redis://localhost", client=redis)

    await store.close()

    assert redis.closed is True
