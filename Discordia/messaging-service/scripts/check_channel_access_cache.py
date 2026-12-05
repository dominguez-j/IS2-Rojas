"""Verifica la caché Redis de autorizaciones contra una instancia real.

Uso:
    cd messaging-service
    uv run python scripts/check_channel_access_cache.py

Toma la URL de CHANNEL_ACCESS_CACHE_REDIS_URL y, si está vacía, de REDIS_URL.
No imprime credenciales.
"""

import asyncio
import sys
from contextlib import suppress
from datetime import UTC, datetime
from pathlib import Path
from urllib.parse import urlparse
from uuid import UUID, uuid4

from redis.asyncio import Redis

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from app.adapter.outbound.persistence.redis_channel_access_cache import (  # noqa: E402
    RedisChannelAccessCache,
)
from app.application.model.channel_access import ChannelAccess  # noqa: E402
from app.application.model.channel_access_cache import (  # noqa: E402
    ChannelAccessCacheEntry,
)
from app.core.config import settings  # noqa: E402

PREFIX = "messaging:auth:selftest"


def _cache_url() -> str:
    configured = settings.channel_access_cache_redis_url
    if configured is not None and configured.get_secret_value().strip():
        return configured.get_secret_value()
    return settings.redis_url.get_secret_value()


def _safe_target(url: str) -> str:
    parsed = urlparse(url)
    host = parsed.hostname or "?"
    port = parsed.port or 6379
    return f"{parsed.scheme}://{host}:{port}"


async def _cleanup(url: str, channel_id: UUID, username: str) -> int:
    client = Redis.from_url(url, decode_responses=True)
    keys = [
        f"{PREFIX}:channel:{channel_id}:{username}",
        f"{PREFIX}:revision:channel:{channel_id}",
        f"{PREFIX}:revision:user:{username}",
    ]
    try:
        return await client.delete(*keys)
    finally:
        await client.aclose()


async def main() -> None:
    url = _cache_url()
    print(f"Redis de prueba: {_safe_target(url)}")

    cache = RedisChannelAccessCache.from_url(url, key_prefix=PREFIX)
    channel_id = uuid4()
    username = "selftest-user"
    access = ChannelAccess(
        channel_id=channel_id,
        server_id=uuid4(),
        type="TEXT",
        permissions=frozenset({"view_channels", "send_messages"}),
        blocked_words=frozenset({"spam"}),
    )
    entry = ChannelAccessCacheEntry(
        access=access,
        stored_at=datetime.now(UTC),
        channel_revision=0,
        user_revision=0,
    )

    try:
        await cache.store(channel_id, username, entry, retention_seconds=30)
        lookup = await cache.lookup(channel_id, username)
        assert lookup.entry is not None, "la entrada no se recuperó"
        assert lookup.entry.access == access, "la entrada no coincide"
        assert lookup.channel_revision == 0
        assert lookup.user_revision == 0
        print("OK  store + lookup")

        await cache.invalidate_channel(channel_id)
        lookup = await cache.lookup(channel_id, username)
        assert lookup.channel_revision == 1
        print("OK  invalidate_channel")

        await cache.invalidate_user(username)
        lookup = await cache.lookup(channel_id, username)
        assert lookup.user_revision == 1
        print("OK  invalidate_user")

        print("Caché Redis verificada correctamente.")
    finally:
        with suppress(Exception):
            await cache.close()
        try:
            removed = await _cleanup(url, channel_id, username)
            print(f"Limpieza: {removed} claves de prueba eliminadas.")
        except Exception as error:
            print(f"ADVERTENCIA: no se pudo limpiar la prueba: {type(error).__name__}: {error}")


if __name__ == "__main__":
    asyncio.run(main())
