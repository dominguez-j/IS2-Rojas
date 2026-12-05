"""Entradas y lecturas de la caché de autorización de canales."""

from dataclasses import dataclass
from datetime import datetime

from app.application.model.channel_access import ChannelAccess


@dataclass(frozen=True, slots=True)
class ChannelAccessCacheEntry:
    """Autorización resuelta junto con las revisiones que la hacen vigente."""

    access: ChannelAccess
    stored_at: datetime
    channel_revision: int
    user_revision: int


@dataclass(frozen=True, slots=True)
class ChannelAccessCacheLookup:
    """Resultado de consultar la caché y las revisiones actuales en una sola operación."""

    entry: ChannelAccessCacheEntry | None
    channel_revision: int
    user_revision: int
