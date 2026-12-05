"""Operational probes. These endpoints are internal and not exposed via the gateway."""

from collections.abc import Awaitable, Callable

from fastapi import APIRouter, Response, status

DatabaseReady = Callable[[], Awaitable[bool]]


def health_router(database_ready: DatabaseReady) -> APIRouter:
    """Build the liveness/readiness router for the ASGI application."""
    router = APIRouter(tags=["health"], include_in_schema=False)

    @router.get("/internal/livez", status_code=status.HTTP_204_NO_CONTENT)
    async def livez() -> Response:
        """Process and event loop can progress; no external dependency is checked."""
        return Response(status_code=status.HTTP_204_NO_CONTENT)

    @router.get("/internal/readyz")
    async def readyz(response: Response) -> dict[str, str]:
        """Critical dependencies (PostgreSQL) are reachable."""
        if await database_ready():
            return {"status": "ready"}
        response.status_code = status.HTTP_503_SERVICE_UNAVAILABLE
        return {"status": "not-ready"}

    return router
