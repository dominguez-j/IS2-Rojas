from datetime import UTC, datetime, timedelta

import pytest

from app.application.errors import InvalidHistoryQueryError
from app.application.port.inbound.points import ListPointsHistoryCommand
from app.application.service.points import (
    GetPointsBalanceService,
    ListPointPackagesService,
    ListPointsHistoryService,
)
from tests.support import (
    FakePointPackageRepository,
    FakePointsLedgerRepository,
    ledger_entry,
    point_package,
)


async def test_lists_the_active_packages() -> None:
    packages = [point_package("points-100", 100), point_package("points-550", 550)]

    listed = await ListPointPackagesService(FakePointPackageRepository(packages)).execute()

    assert listed == packages


async def test_balance_is_the_sum_of_the_user_movements_only() -> None:
    ledger = FakePointsLedgerRepository()
    ledger.seed("lucia", ledger_entry(100), ledger_entry(550))
    ledger.seed("mateo", ledger_entry(1200))

    assert await GetPointsBalanceService(ledger).execute("lucia") == 650


async def test_balance_without_movements_is_zero() -> None:
    assert await GetPointsBalanceService(FakePointsLedgerRepository()).execute("lucia") == 0


def _history(ledger: FakePointsLedgerRepository) -> ListPointsHistoryService:
    return ListPointsHistoryService(ledger, default_limit=2, max_limit=3)


async def test_history_returns_the_most_recent_movements_with_the_default_limit() -> None:
    now = datetime.now(UTC)
    oldest = ledger_entry(100, created_at=now - timedelta(days=2))
    middle = ledger_entry(550, created_at=now - timedelta(days=1))
    newest = ledger_entry(1200, created_at=now)
    ledger = FakePointsLedgerRepository()
    ledger.seed("lucia", oldest, newest, middle)

    history = await _history(ledger).execute(ListPointsHistoryCommand(username="lucia"))

    assert history == [newest, middle]


@pytest.mark.parametrize("limit", [0, 4])
async def test_history_rejects_a_limit_out_of_range(limit: int) -> None:
    with pytest.raises(InvalidHistoryQueryError):
        await _history(FakePointsLedgerRepository()).execute(
            ListPointsHistoryCommand(username="lucia", limit=limit)
        )
