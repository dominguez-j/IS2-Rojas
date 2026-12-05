"""Consulta de sesiones revocadas en el Redis compartido con el API Gateway."""

from collections.abc import Iterable
from typing import Protocol
from uuid import UUID

from redis.asyncio import Redis

_KEY_PREFIX = "auth:revoked-session:"


class _RedisLike(Protocol):
    async def exists(self, name: str) -> int: ...

    async def mget(self, keys: list[str]) -> list[str | None]: ...

    async def aclose(self) -> None: ...


class RedisSessionRevocationStore:
    def __init__(self, redis_url: str, *, client: _RedisLike | None = None) -> None:
        self._redis: _RedisLike = client or Redis.from_url(redis_url, decode_responses=True)

    async def is_revoked(self, session_id: UUID) -> bool:
        return bool(await self._redis.exists(f"{_KEY_PREFIX}{session_id}"))

    async def revoked_among(
        self,
        session_ids: Iterable[UUID],
        *,
        chunk_size: int = 500,
    ) -> set[UUID]:
        """Devuelve las sesiones revocadas de un lote, con un `MGET` por bloque."""
        if chunk_size <= 0:
            raise ValueError("chunk_size debe ser mayor que cero")

        unique = list(dict.fromkeys(session_ids))
        revoked: set[UUID] = set()
        for start in range(0, len(unique), chunk_size):
            chunk = unique[start : start + chunk_size]
            values = await self._redis.mget([f"{_KEY_PREFIX}{session_id}" for session_id in chunk])
            revoked.update(
                session_id for session_id, value in zip(chunk, values, strict=True) if value
            )
        return revoked

    async def close(self) -> None:
        await self._redis.aclose()
