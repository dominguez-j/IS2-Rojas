"""Pruebas de integración de compras y acreditación contra PostgreSQL.

Se saltan si la base configurada no está disponible.
"""

import asyncio
from collections.abc import AsyncIterator
from dataclasses import replace
from datetime import timedelta
from uuid import uuid4

import pytest
from sqlalchemy import delete, text
from sqlalchemy.ext.asyncio import AsyncEngine, async_sessionmaker, create_async_engine

from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.models import PointPurchaseModel, PointsLedgerModel
from app.adapter.outbound.persistence.points_repository import SqlAlchemyPointsLedgerRepository
from app.adapter.outbound.persistence.purchase_repository import SqlAlchemyPurchaseRepository
from app.application.model.purchase import (
    PURCHASE_APPROVED,
    PURCHASE_REFUND_PENDING,
    PURCHASE_REFUNDED,
    PURCHASE_REJECTED,
    REFUND_NOT_APPROVED,
    REFUND_POINTS_SPENT,
    REFUND_STARTED,
)
from app.core.config import settings
from app.core.database import async_database_url
from tests.support import point_purchase

TEST_USERNAME = "test-purchases"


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
            delete(PointsLedgerModel).where(PointsLedgerModel.username == TEST_USERNAME)
        )
        await connection.execute(
            delete(PointPurchaseModel).where(PointPurchaseModel.username == TEST_USERNAME)
        )
    await engine.dispose()


def _repositories(
    engine: AsyncEngine,
) -> tuple[SqlAlchemyPurchaseRepository, SqlAlchemyPointsLedgerRepository]:
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    return SqlAlchemyPurchaseRepository(sessions), SqlAlchemyPointsLedgerRepository(sessions)


async def test_the_same_idempotency_key_keeps_a_single_purchase(engine: AsyncEngine) -> None:
    purchases, _ = _repositories(engine)
    purchase = point_purchase(username=TEST_USERNAME, checkout_url=None)

    stored, created = await purchases.create_if_absent(purchase)
    again, created_again = await purchases.create_if_absent(replace(purchase, id=uuid4()))

    assert created is True
    assert created_again is False
    assert again.id == stored.id == purchase.id


async def test_attaches_the_checkout_url(engine: AsyncEngine) -> None:
    purchases, _ = _repositories(engine)
    purchase, _ = await purchases.create_if_absent(
        point_purchase(username=TEST_USERNAME, checkout_url=None)
    )

    await purchases.attach_checkout(purchase.id, "https://mp.test/pay")

    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.checkout_url == "https://mp.test/pay"


async def test_concurrent_approvals_credit_the_points_only_once(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase, _ = await purchases.create_if_absent(
        point_purchase(username=TEST_USERNAME, points=550)
    )

    results = await asyncio.gather(*(purchases.approve(purchase.id, "pay-1") for _ in range(5)))

    assert results.count(True) == 1
    assert await ledger.balance_of(TEST_USERNAME) == 550
    history = await ledger.history_of(TEST_USERNAME, limit=10)
    assert [(entry.points, entry.reason) for entry in history] == [(550, "purchase")]
    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_APPROVED


async def test_a_rejection_never_overrides_an_approval(engine: AsyncEngine) -> None:
    purchases, _ = _repositories(engine)
    purchase, _ = await purchases.create_if_absent(point_purchase(username=TEST_USERNAME))

    assert await purchases.reject(purchase.id, "pay-1") is True
    assert await purchases.approve(purchase.id, "pay-2") is True
    assert await purchases.reject(purchase.id, "pay-3") is False

    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_APPROVED


async def test_a_rejected_purchase_is_recorded_without_credit(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase, _ = await purchases.create_if_absent(point_purchase(username=TEST_USERNAME))

    await purchases.reject(purchase.id, "pay-1")

    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_REJECTED
    assert await ledger.balance_of(TEST_USERNAME) == 0


async def test_unknown_purchases_are_not_found(engine: AsyncEngine) -> None:
    purchases, _ = _repositories(engine)

    assert await purchases.find(uuid4()) is None
    assert await purchases.approve(uuid4(), "pay-1") is False


async def _approved(purchases: SqlAlchemyPurchaseRepository, points: int = 100):
    purchase, _ = await purchases.create_if_absent(
        point_purchase(username=TEST_USERNAME, points=points)
    )
    await purchases.approve(purchase.id, f"pay-{purchase.id}")
    return purchase


async def test_a_refund_takes_the_points_back_and_is_confirmed(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase = await _approved(purchases)

    assert await purchases.start_refund(purchase.id) == REFUND_STARTED
    assert await ledger.balance_of(TEST_USERNAME) == 0
    assert await purchases.complete_refund(purchase.id) is True
    assert await purchases.complete_refund(purchase.id) is False

    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_REFUNDED
    assert found.provider_payment_id == f"pay-{purchase.id}"
    history = await ledger.history_of(TEST_USERNAME, limit=10)
    assert sorted((entry.points, entry.reason) for entry in history) == [
        (-100, "refund"),
        (100, "purchase"),
    ]
    assert all(entry.refundable_until is None for entry in history)


async def test_a_cancelled_refund_gives_the_points_back(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase = await _approved(purchases)
    await purchases.start_refund(purchase.id)

    assert await purchases.cancel_refund(purchase.id) is True
    assert await purchases.cancel_refund(purchase.id) is False

    assert await ledger.balance_of(TEST_USERNAME) == 100
    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_APPROVED


async def test_a_refund_needs_the_points_of_the_purchase(engine: AsyncEngine) -> None:
    purchases, _ = _repositories(engine)
    first = await _approved(purchases)
    async with engine.begin() as connection:
        await connection.execute(
            text(
                "INSERT INTO points_ledger (id, username, points, reason) "
                "VALUES (gen_random_uuid(), :username, -50, 'spend')"
            ),
            {"username": TEST_USERNAME},
        )

    assert await purchases.start_refund(first.id) == REFUND_POINTS_SPENT
    found = await purchases.find(first.id)
    assert found is not None
    assert found.status == PURCHASE_APPROVED
    assert await purchases.start_refund(uuid4()) == REFUND_NOT_APPROVED


async def test_concurrent_refunds_never_leave_a_negative_balance(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    first = await _approved(purchases)
    second = await _approved(purchases)
    async with engine.begin() as connection:
        await connection.execute(
            text(
                "INSERT INTO points_ledger (id, username, points, reason) "
                "VALUES (gen_random_uuid(), :username, -100, 'spend')"
            ),
            {"username": TEST_USERNAME},
        )

    results = await asyncio.gather(
        purchases.start_refund(first.id), purchases.start_refund(second.id)
    )

    assert sorted(results) == sorted([REFUND_STARTED, REFUND_POINTS_SPENT])
    assert await ledger.balance_of(TEST_USERNAME) == 0


async def test_an_approval_after_a_refund_does_not_credit_again(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase = await _approved(purchases)
    await purchases.start_refund(purchase.id)

    assert await purchases.approve(purchase.id, f"pay-{purchase.id}") is False

    found = await purchases.find(purchase.id)
    assert found is not None
    assert found.status == PURCHASE_REFUND_PENDING
    assert await ledger.balance_of(TEST_USERNAME) == 0


async def test_the_history_tells_until_when_a_purchase_is_refundable(engine: AsyncEngine) -> None:
    purchases, ledger = _repositories(engine)
    purchase = await _approved(purchases)

    [entry] = await ledger.history_of(TEST_USERNAME, limit=10)

    assert entry.purchase_id == purchase.id
    assert entry.refundable_until == purchase.created_at + timedelta(days=7)
