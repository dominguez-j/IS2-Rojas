"""Pruebas de integración de las posiciones de lectura contra PostgreSQL.

Se saltan si la base configurada no está disponible (por ejemplo, sin `docker compose up`).
"""

from collections.abc import AsyncIterator
from uuid import uuid4

import pytest
from sqlalchemy import delete, text
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.models import ChannelReadStateModel
from app.adapter.outbound.persistence.read_state_repository import SqlAlchemyReadStateRepository
from app.core.config import settings
from app.core.database import async_database_url

TEST_USERNAME = "test-read-states"


@pytest.fixture
async def repository() -> AsyncIterator[SqlAlchemyReadStateRepository]:
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
    except Exception:
        await engine.dispose()
        pytest.skip("PostgreSQL no disponible")

    await run_migrations(engine, settings.migration_path)
    yield SqlAlchemyReadStateRepository(async_sessionmaker(engine, expire_on_commit=False))

    async with engine.begin() as connection:
        await connection.execute(
            delete(ChannelReadStateModel).where(ChannelReadStateModel.username == TEST_USERNAME)
        )
    await engine.dispose()


@pytest.mark.asyncio
async def test_advance_creates_the_position_and_never_moves_it_backwards(
    repository: SqlAlchemyReadStateRepository,
) -> None:
    channel_id = uuid4()
    other_channel_id = uuid4()

    await repository.advance(TEST_USERNAME, channel_id, 5)
    await repository.advance(TEST_USERNAME, channel_id, 3)

    found = await repository.find_last_read(TEST_USERNAME, [channel_id, other_channel_id])
    assert found == {channel_id: 5}

    await repository.advance(TEST_USERNAME, channel_id, 9)
    assert await repository.find_last_read(TEST_USERNAME, [channel_id]) == {channel_id: 9}


@pytest.mark.asyncio
async def test_advance_many_moves_several_positions_without_going_backwards(
    repository: SqlAlchemyReadStateRepository,
) -> None:
    ahead_id = uuid4()
    behind_id = uuid4()
    await repository.advance(TEST_USERNAME, ahead_id, 8)

    await repository.advance_many(TEST_USERNAME, {ahead_id: 5, behind_id: 4})
    await repository.advance_many(TEST_USERNAME, {})

    found = await repository.find_last_read(TEST_USERNAME, [ahead_id, behind_id])
    assert found == {ahead_id: 8, behind_id: 4}


@pytest.mark.asyncio
async def test_find_last_read_is_scoped_to_the_user(
    repository: SqlAlchemyReadStateRepository,
) -> None:
    channel_id = uuid4()
    await repository.advance(TEST_USERNAME, channel_id, 2)

    assert await repository.find_last_read("otro-usuario", [channel_id]) == {}
    assert await repository.find_last_read(TEST_USERNAME, []) == {}
