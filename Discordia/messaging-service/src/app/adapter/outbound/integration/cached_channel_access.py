"""Caché read-through de las autorizaciones resueltas por Server Service."""

import asyncio
from collections import OrderedDict
from collections.abc import Callable
from datetime import UTC, datetime
from uuid import UUID

from app.application.errors import ChannelAccessUnavailableError
from app.application.model.channel_access import ChannelAccess
from app.application.model.channel_access_cache import (
    ChannelAccessCacheEntry,
    ChannelAccessCacheLookup,
)
from app.application.model.read_state import VisibleChannel
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.channel_access_cache import ChannelAccessCache
from app.core.logging import get_logger

log = get_logger()


class CachedChannelAccess:
    """Evita repetir la consulta HTTP mientras la autorización siga vigente.

    Si Server Service no responde, una entrada vencida pero todavía retenida se puede usar como
    último recurso. Nunca se inventa una autorización: sin entrada y sin Server se propaga el error.
    """

    def __init__(
        self,
        delegate: ChannelAccessPort,
        cache: ChannelAccessCache,
        *,
        ttl_seconds: float,
        stale_if_error_seconds: float,
        clock: Callable[[], datetime] | None = None,
        max_locks: int = 1024,
    ) -> None:
        if max_locks <= 0:
            raise ValueError("max_locks debe ser mayor que cero")
        self._delegate = delegate
        self._cache = cache
        self._ttl = ttl_seconds
        self._stale = stale_if_error_seconds
        self._clock = clock or (lambda: datetime.now(UTC))
        # Un lock por clave evita que N requests concurrentes golpeen Server al vencer una entrada.
        # El LRU acota la memoria: si una clave se evicciona mientras se usa, el peor caso es que
        # dos requests concurrentes resuelvan la misma autorización una vez.
        self._locks: OrderedDict[tuple[UUID, str], asyncio.Lock] = OrderedDict()
        self._max_locks = max_locks

    async def authorize(self, channel_id: UUID, username: str) -> ChannelAccess:
        normalized = username.strip().lower()
        lock = self._lock_for((channel_id, normalized))
        async with lock:
            lookup = await self._lookup(channel_id, username)
            if lookup is not None and lookup.entry is not None:
                entry = lookup.entry
                if self._is_valid(entry, lookup) and self._age_seconds(entry) <= self._ttl:
                    log.debug(
                        "channel_access_cache_hit",
                        channel_id=str(channel_id),
                        username=normalized,
                        age_ms=self._age_milliseconds(entry),
                    )
                    return entry.access

            try:
                access = await self._delegate.authorize(channel_id, username)
            except ChannelAccessUnavailableError:
                if lookup is not None and lookup.entry is not None:
                    entry = lookup.entry
                    if (
                        self._is_valid(entry, lookup)
                        and self._age_seconds(entry) <= self._ttl + self._stale
                    ):
                        log.warning(
                            "channel_access_cache_stale_served",
                            channel_id=str(channel_id),
                            username=normalized,
                            age_ms=self._age_milliseconds(entry),
                        )
                        return entry.access
                raise

            if lookup is not None:
                entry = ChannelAccessCacheEntry(
                    access=access,
                    stored_at=self._clock(),
                    channel_revision=lookup.channel_revision,
                    user_revision=lookup.user_revision,
                )
                try:
                    await self._cache.store(
                        channel_id,
                        username,
                        entry,
                        retention_seconds=self._ttl + self._stale,
                    )
                except Exception:
                    log.warning(
                        "channel_access_cache_store_failed",
                        channel_id=str(channel_id),
                        username=normalized,
                        exc_info=True,
                    )
                else:
                    log.debug(
                        "channel_access_cache_miss",
                        channel_id=str(channel_id),
                        username=normalized,
                    )
            return access

    async def list_visible_channels(self, username: str) -> list[VisibleChannel]:
        return await self._delegate.list_visible_channels(username)

    def _lock_for(self, key: tuple[UUID, str]) -> asyncio.Lock:
        lock = self._locks.get(key)
        if lock is None:
            if len(self._locks) >= self._max_locks:
                self._locks.popitem(last=False)
            lock = asyncio.Lock()
            self._locks[key] = lock
        else:
            self._locks.move_to_end(key)
        return lock

    async def _lookup(self, channel_id: UUID, username: str) -> ChannelAccessCacheLookup | None:
        try:
            return await self._cache.lookup(channel_id, username)
        except Exception:
            # Redis es opcional: si falla, la operación sigue contra Server Service.
            log.warning(
                "channel_access_cache_lookup_failed",
                channel_id=str(channel_id),
                username=username.strip().lower(),
                exc_info=True,
            )
            return None

    @staticmethod
    def _is_valid(entry: ChannelAccessCacheEntry, lookup: ChannelAccessCacheLookup) -> bool:
        return (
            entry.channel_revision == lookup.channel_revision
            and entry.user_revision == lookup.user_revision
        )

    def _age_seconds(self, entry: ChannelAccessCacheEntry) -> float:
        stored_at = entry.stored_at
        if stored_at.tzinfo is None:
            stored_at = stored_at.replace(tzinfo=UTC)
        return max(0.0, (self._clock() - stored_at).total_seconds())

    def _age_milliseconds(self, entry: ChannelAccessCacheEntry) -> int:
        return int(self._age_seconds(entry) * 1000)
