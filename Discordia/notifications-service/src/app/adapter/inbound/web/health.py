"""Operational health probes for the Cloud Run service."""

from asyncio import timeout
from collections.abc import Awaitable, Callable
from typing import Protocol

from faststream.asgi import AsgiResponse, get
from faststream.asgi.types import ASGIApp, Scope

READINESS_TIMEOUT_SECONDS = 2.0


class BrokerHealth(Protocol):
    """Minimal broker capability required by the readiness probe."""

    def ping(self, timeout: float | None = None) -> Awaitable[bool]: ...


@get
async def liveness(_: Scope) -> AsgiResponse:
    """Report that the process and event loop can make progress."""
    return AsgiResponse(b"", status_code=204)


def readiness(
    broker: BrokerHealth,
    database_ready: Callable[[], Awaitable[bool]] | None = None,
) -> Callable[[Scope], Awaitable[AsgiResponse]]:
    """Build a probe that checks the broker and, when supplied, PostgreSQL."""

    @get
    async def check(_: Scope) -> AsgiResponse:
        try:
            async with timeout(READINESS_TIMEOUT_SECONDS):
                is_ready = await broker.ping(timeout=READINESS_TIMEOUT_SECONDS)
                if is_ready and database_ready is not None:
                    is_ready = await database_ready()
        except Exception:
            is_ready = False

        return AsgiResponse(b"", status_code=204 if is_ready else 503)

    return check


def health_routes(
    broker: BrokerHealth,
    database_ready: Callable[[], Awaitable[bool]] | None = None,
) -> list[tuple[str, ASGIApp]]:
    """Return the internal routes consumed by Cloud Run probes."""
    return [
        ("/internal/livez", liveness),
        ("/internal/readyz", readiness(broker, database_ready)),
    ]
