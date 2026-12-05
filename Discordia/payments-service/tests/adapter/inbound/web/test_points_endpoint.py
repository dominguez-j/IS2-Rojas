from datetime import UTC, datetime

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.points import points_router
from app.adapter.inbound.web.problem_details import register_problem_details
from tests.support import (
    FakePointPackageRepository,
    FakePointsLedgerRepository,
    access_token,
    ledger_entry,
    payments_dependencies,
    point_package,
)

PACKAGES_PATH = "/api/v1/points/packages"
BALANCE_PATH = "/api/v1/points/balance"
HISTORY_PATH = "/api/v1/points/history"


def _client(
    *,
    packages: FakePointPackageRepository | None = None,
    ledger: FakePointsLedgerRepository | None = None,
) -> TestClient:
    dependencies = payments_dependencies(packages=packages, ledger=ledger)
    app = FastAPI()
    register_problem_details(app)
    app.include_router(points_router(lambda: dependencies))
    return TestClient(app)


def _authorization(username: str = "lucia") -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}"}


def test_lists_the_packages_with_the_price_defined_by_the_backend() -> None:
    packages = FakePointPackageRepository([point_package("points-100", 100)])

    response = _client(packages=packages).get(PACKAGES_PATH, headers=_authorization())

    assert response.status_code == 200
    assert response.json() == {
        "items": [{"id": "points-100", "points": 100, "priceCents": 100000, "currency": "ARS"}]
    }


def test_returns_the_balance_of_the_token_owner() -> None:
    ledger = FakePointsLedgerRepository()
    ledger.seed("lucia", ledger_entry(100), ledger_entry(550))
    ledger.seed("mateo", ledger_entry(1200))

    response = _client(ledger=ledger).get(BALANCE_PATH, headers=_authorization("lucia"))

    assert response.status_code == 200
    assert response.json() == {"balance": 650}


def test_returns_the_history_of_the_token_owner() -> None:
    created_at = datetime(2026, 10, 29, 12, 0, tzinfo=UTC)
    entry = ledger_entry(550, package_id="points-550", created_at=created_at)
    ledger = FakePointsLedgerRepository()
    ledger.seed("lucia", entry)
    ledger.seed("mateo", ledger_entry(1200))

    response = _client(ledger=ledger).get(HISTORY_PATH, headers=_authorization("lucia"))

    assert response.status_code == 200
    assert response.json() == {
        "items": [
            {
                "id": str(entry.id),
                "points": 550,
                "reason": "purchase",
                "packageId": "points-550",
                "createdAt": "2026-10-29T12:00:00Z",
                "purchaseId": None,
                "refundableUntil": None,
            }
        ]
    }


def test_history_with_a_limit_out_of_range_is_a_problem_detail() -> None:
    response = _client().get(f"{HISTORY_PATH}?limit=0", headers=_authorization())

    assert response.status_code == 422
    assert response.headers["content-type"] == "application/problem+json"
    assert response.json()["type"].endswith("/invalid_payload")


@pytest.mark.parametrize("path", [PACKAGES_PATH, BALANCE_PATH, HISTORY_PATH])
def test_every_endpoint_requires_a_valid_token(path: str) -> None:
    client = _client()

    missing = client.get(path)
    expired = client.get(path, headers={"Authorization": f"Bearer {access_token(expires_in=-5)}"})

    assert missing.status_code == 401
    assert expired.status_code == 401
    assert missing.json()["type"].endswith("/unauthorized")
