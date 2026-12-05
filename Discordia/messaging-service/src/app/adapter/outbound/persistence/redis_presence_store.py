"""Estado de actividad en el Redis compartido entre réplicas de Messaging."""

from collections.abc import Iterable, Sequence
from typing import Protocol, cast

from redis.asyncio import Redis

from app.application.model.presence import CHOSEN_STATES, ChosenState, PresenceStatus


class _RedisLike(Protocol):
    async def zadd(self, name: str, mapping: dict[str, float]) -> int: ...

    async def zrem(self, name: str, *values: str) -> int: ...

    async def zremrangebyscore(self, name: str, min: float | str, max: float | str) -> int: ...

    async def zcard(self, name: str) -> int: ...

    async def zrangebyscore(
        self, name: str, min: float | str, max: float | str, start: int, num: int
    ) -> list[str]: ...

    async def mget(self, keys: list[str]) -> list[str | None]: ...

    async def set(self, name: str, value: str, get: bool = False) -> str | bool | None: ...

    async def aclose(self) -> None: ...


class RedisPresenceStore:
    """Claves:

    - `<prefix>:connections:<username>`: conjunto ordenado conexión → vencimiento.
    - `<prefix>:chosen:<username>`: último estado elegido conocido de User Service.
    - `<prefix>:published:<username>`: último estado visible avisado, para no repetir avisos.
    - `<prefix>:checks`: agenda usuario → momento en que hay que volver a calcularlo.

    Las operaciones no son transaccionales entre sí: el aviso es best-effort y un cálculo
    concurrente en otra réplica a lo sumo repite la consulta del cliente. `swap_published` sí es
    atómico, y es lo que evita avisar dos veces el mismo cambio.
    """

    def __init__(self, redis: _RedisLike, *, key_prefix: str) -> None:
        self._redis = redis
        self._prefix = key_prefix.rstrip(":")

    @classmethod
    def from_url(cls, url: str, *, key_prefix: str) -> "RedisPresenceStore":
        return cls(
            cast(_RedisLike, Redis.from_url(url, decode_responses=True)), key_prefix=key_prefix
        )

    async def add_connection(self, username: str, connection_id: str, expires_at: float) -> None:
        await self._redis.zadd(self._connections(username), {connection_id: expires_at})

    async def refresh_connections(
        self, connections: Sequence[tuple[str, str]], expires_at: float
    ) -> None:
        for username, connection_id in connections:
            await self._redis.zadd(self._connections(username), {connection_id: expires_at})

    async def remove_connection(self, username: str, connection_id: str) -> None:
        await self._redis.zrem(self._connections(username), connection_id)

    async def connected(self, usernames: Iterable[str], now: float) -> dict[str, bool]:
        result: dict[str, bool] = {}
        for username in usernames:
            key = self._connections(username)
            await self._redis.zremrangebyscore(key, "-inf", now)
            result[username] = await self._redis.zcard(key) > 0
        return result

    async def chosen_states(self, usernames: Iterable[str]) -> dict[str, ChosenState | None]:
        names = list(usernames)
        if not names:
            return {}
        values = await self._redis.mget([self._chosen(name) for name in names])
        return {
            name: cast(ChosenState, value) if value in CHOSEN_STATES else None
            for name, value in zip(names, values, strict=True)
        }

    async def save_chosen_state(self, username: str, state: ChosenState) -> None:
        await self._redis.set(self._chosen(username), state)

    async def swap_published(self, username: str, status: PresenceStatus) -> str | None:
        previous = await self._redis.set(self._published(username), status, get=True)
        return previous if isinstance(previous, str) else None

    async def schedule_check(self, username: str, at: float) -> None:
        await self._redis.zadd(self._checks(), {self._normalize(username): at})

    async def due_checks(self, now: float, limit: int) -> list[str]:
        due = await self._redis.zrangebyscore(self._checks(), "-inf", now, 0, limit)
        claimed: list[str] = []
        for username in due:
            # Solo la réplica que logra retirarlo lo revisa.
            if await self._redis.zrem(self._checks(), username):
                claimed.append(username)
        return claimed

    async def close(self) -> None:
        await self._redis.aclose()

    def _connections(self, username: str) -> str:
        return f"{self._prefix}:connections:{self._normalize(username)}"

    def _chosen(self, username: str) -> str:
        return f"{self._prefix}:chosen:{self._normalize(username)}"

    def _published(self, username: str) -> str:
        return f"{self._prefix}:published:{self._normalize(username)}"

    def _checks(self) -> str:
        return f"{self._prefix}:checks"

    @staticmethod
    def _normalize(username: str) -> str:
        return username.strip().lower()
