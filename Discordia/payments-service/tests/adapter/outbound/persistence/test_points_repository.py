"""Pruebas de integración del catálogo y del libro de puntos contra PostgreSQL.

Se saltan si la base configurada no está disponible.
"""

from collections.abc import AsyncIterator
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from sqlalchemy import delete, insert, text
from sqlalchemy.ext.asyncio import AsyncEngine, async_sessionmaker, create_async_engine

from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.models import PointsLedgerModel
from app.adapter.outbound.persistence.points_repository import (
    SqlAlchemyPointPackageRepository,
    SqlAlchemyPointsLedgerRepository,
)
from app.core.config import settings
from app.core.database import async_database_url

TEST_USERNAME = "test-points"
OTHER_USERNAME = "test-points-other"


@pytest.fixture
async def engine() -> AsyncIterator[AsyncEngine]:
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
    except Exception:
        await engine.dispose()
        pytest.skip("PostgreSQL no disponible")

    await run_migrations(engine, settings.migration_path)
    yield engine

    async with engine.begin() as connection:
        await connection.execute(
            delete(PointsLedgerModel).where(
                PointsLedgerModel.username.in_([TEST_USERNAME, OTHER_USERNAME])
            )
        )
    await engine.dispose()


async def _seed(engine: AsyncEngine, username: str, points: int, created_at: datetime) -> None:
    async with engine.begin() as connection:
        await connection.execute(
            insert(PointsLedgerModel).values(
                id=uuid4(),
                username=username,
                points=points,
                reason="purchase",
                package_id="points-100",
                created_at=created_at,
            )
        )


async def test_migrations_load_the_initial_catalog_in_display_order(engine: AsyncEngine) -> None:
    repository = SqlAlchemyPointPackageRepository(async_sessionmaker(engine))

    packages = await repository.list_active()

    assert [package.id for package in packages][:3] == ["points-100", "points-550", "points-1200"]
    assert all(package.price_cents > 0 for package in packages)


async def test_finds_an_active_package_by_id(engine: AsyncEngine) -> None:
    repository = SqlAlchemyPointPackageRepository(async_sessionmaker(engine))

    package = await repository.find_active("points-550")

    assert package is not None
    assert (package.points, package.price_cents, package.currency) == (550, 500000, "ARS")
    assert await repository.find_active("points-9999") is None


async def test_balance_and_history_only_include_the_user_movements(engine: AsyncEngine) -> None:
    now = datetime.now(UTC)
    await _seed(engine, TEST_USERNAME, 100, now - timedelta(minutes=2))
    await _seed(engine, TEST_USERNAME, 550, now - timedelta(minutes=1))
    await _seed(engine, OTHER_USERNAME, 1200, now)
    repository = SqlAlchemyPointsLedgerRepository(async_sessionmaker(engine))

    assert await repository.balance_of(TEST_USERNAME) == 650
    assert [entry.points for entry in await repository.history_of(TEST_USERNAME, limit=10)] == [
        550,
        100,
    ]
    assert [entry.points for entry in await repository.history_of(TEST_USERNAME, limit=1)] == [550]


async def test_balance_without_movements_is_zero(engine: AsyncEngine) -> None:
    repository = SqlAlchemyPointsLedgerRepository(async_sessionmaker(engine))

    assert await repository.balance_of(TEST_USERNAME) == 0
    assert await repository.history_of(TEST_USERNAME, limit=10) == []
