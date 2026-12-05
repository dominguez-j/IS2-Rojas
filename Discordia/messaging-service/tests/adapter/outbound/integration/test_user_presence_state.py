"""Tests del cliente de estado elegido de User Service."""

import httpx
import pytest

from app.adapter.outbound.integration.user_presence_state import UserServicePresenceStateClient


def _client(handler) -> UserServicePresenceStateClient:
    return UserServicePresenceStateClient(
        httpx.AsyncClient(transport=httpx.MockTransport(handler)),
        base_url="http://user-service/",
        internal_secret="secret",
    )


@pytest.mark.asyncio
async def test_reads_the_state_with_the_internal_credential() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == "/internal/users/ana/presence-state"
        assert request.headers["Authorization"] == "Internal secret"
        return httpx.Response(200, json={"state": "HIDDEN"})

    assert await _client(handler).fetch("ana") == "HIDDEN"


@pytest.mark.asyncio
async def test_missing_user_has_no_state_and_errors_are_raised() -> None:
    assert await _client(lambda request: httpx.Response(404)).fetch("ana") is None

    with pytest.raises(httpx.HTTPStatusError):
        await _client(lambda request: httpx.Response(503)).fetch("ana")
    with pytest.raises(ValueError):
        await _client(lambda request: httpx.Response(200, json={"state": "AWAY"})).fetch("ana")
