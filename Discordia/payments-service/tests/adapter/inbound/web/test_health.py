from collections.abc import Awaitable, Callable

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.health import health_router


def _client(database_ready: Callable[[], Awaitable[bool]]) -> TestClient:
    app = FastAPI()
    app.include_router(health_router(database_ready))
    return TestClient(app)


async def _ready() -> bool:
    return True


async def _not_ready() -> bool:
    return False


def test_livez_does_not_check_dependencies() -> None:
    response = _client(_not_ready).get("/internal/livez")

    assert response.status_code == 204


def test_readyz_reports_ready() -> None:
    response = _client(_ready).get("/internal/readyz")

    assert response.status_code == 200
    assert response.json() == {"status": "ready"}


def test_readyz_reports_service_unavailable() -> None:
    response = _client(_not_ready).get("/internal/readyz")

    assert response.status_code == 503
    assert response.json() == {"status": "not-ready"}
