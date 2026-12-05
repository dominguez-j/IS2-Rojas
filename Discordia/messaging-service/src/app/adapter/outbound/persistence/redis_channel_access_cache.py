"""Adaptador Redis de la caché de autorización de canales."""

import json
from datetime import datetime
from typing import Protocol
from uuid import UUID

from redis.asyncio import Redis

from app.application.model.channel_access import ChannelAccess
from app.application.model.channel_access_cache import (
    ChannelAccessCacheEntry,
    ChannelAccessCacheLookup,
)
from app.core.logging import get_logger

log = get_logger()


class _RedisLike(Protocol):
    async def mget(self, keys: list[str]) -> list[str | None]: ...

    async def set(self, name: str, value: str, ex: int | None = None) -> object: ...

    async def incr(self, name: str) -> int: ...

    async def expire(self, name: str, time: int) -> object: ...

    async def aclose(self) -> None: ...


class RedisChannelAccessCache:
    """Caché compartida por las réplicas de Messaging.

    Las revisiones por canal y por usuario permiten invalidar sin recorrer claves: la entrada
    guarda las revisiones que leyó antes de consultar a Server y solo se usa si siguen vigentes.
    """

    def __init__(
        self,
        redis: _RedisLike,
        *,
        key_prefix: str,
        revision_ttl_seconds: float = 86400.0,
    ) -> None:
        if revision_ttl_seconds <= 0:
            raise ValueError("revision_ttl_seconds debe ser mayor que cero")
        self._redis = redis
        self._prefix = key_prefix.rstrip(":")
        self._revision_ttl = max(1, int(round(revision_ttl_seconds)))

    @classmethod
    def from_url(
        cls,
        redis_url: str,
        *,
        key_prefix: str,
        revision_ttl_seconds: float = 86400.0,
    ) -> "RedisChannelAccessCache":
        return cls(
            Redis.from_url(redis_url, decode_responses=True),
            key_prefix=key_prefix,
            revision_ttl_seconds=revision_ttl_seconds,
        )

    async def lookup(self, channel_id: UUID, username: str) -> ChannelAccessCacheLookup:
        raw_entry, raw_channel_revision, raw_user_revision = await self._redis.mget(
            [
                self._entry_key(channel_id, username),
                self._channel_revision_key(channel_id),
                self._user_revision_key(username),
            ]
        )
        channel_revision = self._revision(raw_channel_revision)
        user_revision = self._revision(raw_user_revision)
        entry = self._decode_entry(raw_entry, channel_id)
        return ChannelAccessCacheLookup(
            entry=entry,
            channel_revision=channel_revision,
            user_revision=user_revision,
        )

    async def store(
        self,
        channel_id: UUID,
        username: str,
        entry: ChannelAccessCacheEntry,
        *,
        retention_seconds: float,
    ) -> None:
        await self._redis.set(
            self._entry_key(channel_id, username),
            self._encode_entry(entry),
            ex=max(1, int(round(retention_seconds))),
        )

    async def invalidate_channel(self, channel_id: UUID) -> None:
        await self._invalidate(self._channel_revision_key(channel_id))

    async def invalidate_user(self, username: str) -> None:
        await self._invalidate(self._user_revision_key(username))

    async def _invalidate(self, key: str) -> None:
        # El TTL debe superar la retención de las entradas para que una revisión no desaparezca
        # mientras todavía existen autorizaciones guardadas con el valor anterior.
        await self._redis.incr(key)
        await self._redis.expire(key, self._revision_ttl)

    async def close(self) -> None:
        await self._redis.aclose()

    def _entry_key(self, channel_id: UUID, username: str) -> str:
        return f"{self._prefix}:channel:{channel_id}:{self._normalize(username)}"

    def _channel_revision_key(self, channel_id: UUID) -> str:
        return f"{self._prefix}:revision:channel:{channel_id}"

    def _user_revision_key(self, username: str) -> str:
        return f"{self._prefix}:revision:user:{self._normalize(username)}"

    @staticmethod
    def _normalize(username: str) -> str:
        return username.strip().lower()

    @staticmethod
    def _revision(raw: str | None) -> int:
        if raw is None:
            return 0
        try:
            return int(raw)
        except ValueError:
            return 0

    @staticmethod
    def _encode_entry(entry: ChannelAccessCacheEntry) -> str:
        access = entry.access
        return json.dumps(
            {
                "channelId": str(access.channel_id),
                "serverId": str(access.server_id),
                "type": access.type,
                "permissions": sorted(access.permissions),
                "blockedWords": sorted(access.blocked_words),
                "storedAt": entry.stored_at.isoformat(),
                "channelRevision": entry.channel_revision,
                "userRevision": entry.user_revision,
            },
            ensure_ascii=False,
            separators=(",", ":"),
        )

    def _decode_entry(self, raw: str | None, channel_id: UUID) -> ChannelAccessCacheEntry | None:
        if raw is None:
            return None
        try:
            payload = json.loads(raw)
            stored_at = datetime.fromisoformat(str(payload["storedAt"]))
            access = ChannelAccess(
                channel_id=UUID(str(payload["channelId"])),
                server_id=UUID(str(payload["serverId"])),
                type=str(payload["type"]),
                permissions=frozenset(str(item) for item in payload["permissions"]),
                blocked_words=frozenset(str(item) for item in payload.get("blockedWords", [])),
            )
            entry = ChannelAccessCacheEntry(
                access=access,
                stored_at=stored_at,
                channel_revision=int(payload["channelRevision"]),
                user_revision=int(payload["userRevision"]),
            )
        except (KeyError, TypeError, ValueError, json.JSONDecodeError):
            log.warning(
                "channel_access_cache_entry_invalid",
                channel_id=str(channel_id),
            )
            return None
        if entry.access.channel_id != channel_id:
            log.warning(
                "channel_access_cache_entry_mismatch",
                channel_id=str(channel_id),
                cached_channel_id=str(entry.access.channel_id),
            )
            return None
        return entry
