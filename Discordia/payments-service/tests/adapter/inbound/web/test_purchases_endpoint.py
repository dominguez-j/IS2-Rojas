from uuid import uuid4

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.problem_details import register_problem_details
from app.adapter.inbound.web.purchases import purchases_router
from tests.support import (
    FakePaymentProvider,
    FakePointPackageRepository,
    FakePurchaseRepository,
    access_token,
    ledger_entry,
    payments_dependencies,
    point_package,
    point_purchase,
)

PURCHASES_PATH = "/api/v1/points/purchases"
KEY = "idem-key-0001"


def _client(
    *,
    purchases: FakePurchaseRepository | None = None,
    provider: FakePaymentProvider | None = None,
) -> TestClient:
    dependencies = payments_dependencies(
        packages=FakePointPackageRepository([point_package("points-100", 100)]),
        purchases=purchases,
        provider=provider,
    )
    app = FastAPI()
    register_problem_details(app)
    app.include_router(purchases_router(lambda: dependencies))
    return TestClient(app)


def _headers(username: str = "lucia", key: str = KEY) -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}", "Idempotency-Key": key}


def test_creates_the_purchase_and_returns_the_checkout() -> None:
    response = _client().post(PURCHASES_PATH, json={"packageId": "points-100"}, headers=_headers())

    assert response.status_code == 201
    body = response.json()
    assert body["status"] == "pending"
    assert body["points"] == 100
    assert body["priceCents"] == 100000
    assert body["checkoutUrl"] == f"https://checkout.test/{body['id']}"


def test_the_checkout_returns_to_the_web_unless_the_app_asks_for_it() -> None:
    provider = FakePaymentProvider()
    client = _client(provider=provider)

    client.post(PURCHASES_PATH, json={"packageId": "points-100"}, headers=_headers())
    client.post(
        PURCHASES_PATH,
        json={"packageId": "points-100", "returnTo": "app"},
        headers=_headers(key="idem-key-0002"),
    )

    assert provider.returns == ["web", "app"]


def test_an_unknown_return_target_is_rejected() -> None:
    response = _client().post(
        PURCHASES_PATH,
        json={"packageId": "points-100", "returnTo": "https://evil.test"},
        headers=_headers(),
    )

    assert response.status_code == 422


def test_a_repeated_request_returns_the_same_purchase_with_200() -> None:
    client = _client()

    first = client.post(PURCHASES_PATH, json={"packageId": "points-100"}, headers=_headers())
    second = client.post(PURCHASES_PATH, json={"packageId": "points-100"}, headers=_headers())

    assert second.status_code == 200
    assert second.json()["id"] == first.json()["id"]


def test_the_price_sent_by_the_client_is_ignored() -> None:
    response = _client().post(
        PURCHASES_PATH,
        json={"packageId": "points-100", "priceCents": 1},
        headers=_headers(),
    )

    assert response.json()["priceCents"] == 100000


@pytest.mark.parametrize("key", [None, "short", "con espacios"])
def test_requires_a_valid_idempotency_key(key: str | None) -> None:
    headers = {"Authorization": f"Bearer {access_token()}"}
    if key is not None:
        headers["Idempotency-Key"] = key

    response = _client().post(PURCHASES_PATH, json={"packageId": "points-100"}, headers=headers)

    assert response.status_code == 422


def test_an_unknown_package_is_not_found() -> None:
    response = _client().post(PURCHASES_PATH, json={"packageId": "points-9"}, headers=_headers())

    assert response.status_code == 404
    assert response.json()["type"].endswith("/package_not_found")


def test_an_unavailable_provider_is_a_bad_gateway() -> None:
    provider = FakePaymentProvider()
    provider.unavailable = True

    response = _client(provider=provider).post(
        PURCHASES_PATH, json={"packageId": "points-100"}, headers=_headers()
    )

    assert response.status_code == 502
    assert response.json()["type"].endswith("/payment_provider_unavailable")


def test_returns_the_status_of_an_own_purchase_only() -> None:
    purchases = FakePurchaseRepository()
    purchase = point_purchase(username="lucia", status="approved")
    purchases.seed(purchase)
    client = _client(purchases=purchases)

    own = client.get(f"{PURCHASES_PATH}/{purchase.id}", headers=_headers("lucia"))
    foreign = client.get(f"{PURCHASES_PATH}/{purchase.id}", headers=_headers("mateo"))
    missing = client.get(f"{PURCHASES_PATH}/{uuid4()}", headers=_headers("lucia"))

    assert own.status_code == 200
    assert own.json()["status"] == "approved"
    assert foreign.status_code == 404
    assert missing.status_code == 404


def test_purchases_require_a_valid_token() -> None:
    client = _client()

    response = client.post(
        PURCHASES_PATH, json={"packageId": "points-100"}, headers={"Idempotency-Key": KEY}
    )

    assert response.status_code == 401
    assert client.get(f"{PURCHASES_PATH}/{uuid4()}").status_code == 401


def _refund_path(purchase_id: object) -> str:
    return f"{PURCHASES_PATH}/{purchase_id}/refund"


def _approved_purchase(purchases: FakePurchaseRepository, *, points: int = 100):
    purchase = point_purchase(points=points, status="approved", provider_payment_id="pay-1")
    purchases.seed(purchase)
    purchases.ledger.seed(purchase.username, ledger_entry(points))
    return purchase


def test_refunds_an_approved_purchase() -> None:
    purchases = FakePurchaseRepository()
    purchase = _approved_purchase(purchases)

    response = _client(purchases=purchases).post(_refund_path(purchase.id), headers=_headers())

    assert response.status_code == 200
    assert response.json()["status"] == "refunded"


def test_a_refund_of_spent_points_is_a_conflict() -> None:
    purchases = FakePurchaseRepository()
    purchase = _approved_purchase(purchases)
    purchases.ledger.seed("lucia", ledger_entry(-1, reason="spend"))

    response = _client(purchases=purchases).post(_refund_path(purchase.id), headers=_headers())

    assert response.status_code == 409
    assert response.json()["type"].endswith("/points_already_spent")


def test_a_refund_of_another_users_purchase_is_not_found() -> None:
    purchases = FakePurchaseRepository()
    purchase = _approved_purchase(purchases)

    response = _client(purchases=purchases).post(
        _refund_path(purchase.id), headers=_headers("martin")
    )

    assert response.status_code == 404


def test_a_refund_requires_a_token() -> None:
    response = _client().post(_refund_path(uuid4()))

    assert response.status_code == 401
