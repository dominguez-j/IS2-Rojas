import pytest
from fastapi import FastAPI

from app import main
from app.adapter.inbound.web.openapi import OPENAPI_TITLE


def test_composition_root_builds_fastapi_application() -> None:
    assert isinstance(main.app, FastAPI)
    assert main.app.title == OPENAPI_TITLE


@pytest.mark.asyncio
async def test_database_ready_is_false_without_engine(monkeypatch) -> None:
    monkeypatch.setattr(main, "engine", None)

    assert await main.database_ready() is False
