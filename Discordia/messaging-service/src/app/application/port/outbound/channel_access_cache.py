"""Puerto de caché para las autorizaciones resueltas por Server Service."""

from typing import Protocol
from uuid import UUID

from app.application.model.channel_access_cache import (
    ChannelAccessCacheEntry,
    ChannelAccessCacheLookup,
)


class ChannelAccessCache(Protocol):
    """Guarda autorizaciones con vencimiento e invalida por canal o por usuario."""

    async def lookup(self, channel_id: UUID, username: str) -> ChannelAccessCacheLookup: ...

    async def store(
        self,
        channel_id: UUID,
        username: str,
        entry: ChannelAccessCacheEntry,
        *,
        retention_seconds: float,
    ) -> None: ...

    async def invalidate_channel(self, channel_id: UUID) -> None: ...

    async def invalidate_user(self, username: str) -> None: ...

    async def close(self) -> None: ...
