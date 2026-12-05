import asyncio
from collections.abc import Awaitable
from typing import Any

import pytest

from app.adapter.inbound.web import health
from app.adapter.inbound.web.health import liveness, readiness

ASGIMessage = dict[str, Any]


async def response_status(app: Any) -> int:
    messages: list[ASGIMessage] = []

    async def receive() -> ASGIMessage:
        return {"type": "http.request", "body": b"", "more_body": False}

    async def send(message: ASGIMessage) -> None:
        messages.append(message)

    scope = {
        "type": "http",
        "asgi": {"version": "3.0"},
        "http_version": "1.1",
        "method": "GET",
        "scheme": "http",
        "path": "/",
        "raw_path": b"/",
        "query_string": b"",
        "headers": [],
        "client": ("127.0.0.1", 1234),
        "server": ("127.0.0.1", 8080),
    }
    await app(scope, receive, send)

    return next(
        message["status"] for message in messages if message["type"] == "http.response.start"
    )


class BrokerStub:
    def __init__(self, result: bool | Exception) -> None:
        self.result = result

    def ping(self, timeout: float | None = None) -> Awaitable[bool]:
        async def result() -> bool:
            if isinstance(self.result, Exception):
                raise self.result
            return self.result

        return result()


@pytest.mark.asyncio
async def test_liveness_reports_no_content() -> None:
    assert await response_status(liveness) == 204


@pytest.mark.asyncio
@pytest.mark.parametrize("broker_result", [False, RuntimeError("broker unavailable")])
async def test_readiness_reports_unavailable(broker_result: bool | Exception) -> None:
    assert await response_status(readiness(BrokerStub(broker_result))) == 503


@pytest.mark.asyncio
async def test_readiness_reports_ready() -> None:
    assert await response_status(readiness(BrokerStub(True))) == 204


@pytest.mark.asyncio
async def test_readiness_checks_database_when_supplied() -> None:
    async def database_unavailable() -> bool:
        return False

    assert await response_status(readiness(BrokerStub(True), database_unavailable)) == 503


@pytest.mark.asyncio
@pytest.mark.parametrize("slow_dependency", ["broker", "database"])
async def test_readiness_times_out_and_recovers(
    monkeypatch: pytest.MonkeyPatch, slow_dependency: str
) -> None:
    blocked = True
    cancelled = False

    async def check_dependency(dependency: str) -> bool:
        nonlocal cancelled
        if blocked and dependency == slow_dependency:
            try:
                await asyncio.Event().wait()
            finally:
                cancelled = True
        return True

    class SlowBroker:
        async def ping(self, timeout: float | None = None) -> bool:
            return await check_dependency("broker")

    async def database_ready() -> bool:
        return await check_dependency("database")

    monkeypatch.setattr(health, "READINESS_TIMEOUT_SECONDS", 0.01, raising=False)
    probe = readiness(SlowBroker(), database_ready)

    assert await asyncio.wait_for(response_status(probe), timeout=1) == 503
    assert cancelled
    assert await response_status(liveness) == 204

    blocked = False
    assert await response_status(probe) == 204
