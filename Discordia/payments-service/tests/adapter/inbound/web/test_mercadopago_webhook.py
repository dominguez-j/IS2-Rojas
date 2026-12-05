from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.mercadopago_webhook import mercadopago_webhook_router
from app.adapter.inbound.web.problem_details import register_problem_details
from tests.support import (
    FakePaymentProvider,
    FakePurchaseRepository,
    payments_dependencies,
    point_purchase,
    provider_payment,
    webhook_signature,
)

WEBHOOK_PATH = "/api/v1/points/webhooks/mercadopago"
PAYMENT_ID = "1234567890"


def _client(purchases: FakePurchaseRepository, provider: FakePaymentProvider) -> TestClient:
    dependencies = payments_dependencies(purchases=purchases, provider=provider)
    app = FastAPI()
    register_problem_details(app)
    app.include_router(mercadopago_webhook_router(lambda: dependencies))
    return TestClient(app)


def _notify(client: TestClient, *, topic: str = "payment", signature: str | None = None):
    return client.post(
        f"{WEBHOOK_PATH}?data.id={PAYMENT_ID}&type={topic}",
        # El cuerpo es lo que manda Mercado Pago, pero el resultado se lee de su API.
        json={"type": topic, "action": "payment.updated", "data": {"id": PAYMENT_ID}},
        headers={
            "x-signature": signature or webhook_signature(PAYMENT_ID, "req-1"),
            "x-request-id": "req-1",
        },
    )


def _approved_purchase() -> tuple[FakePurchaseRepository, FakePaymentProvider]:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase(points=550)
    purchases.seed(purchase)
    provider.payments[PAYMENT_ID] = provider_payment(purchase, payment_id=PAYMENT_ID)
    return purchases, provider


def test_a_signed_approved_payment_credits_the_points_once() -> None:
    purchases, provider = _approved_purchase()
    client = _client(purchases, provider)

    first = _notify(client)
    repeated = _notify(client)

    assert first.status_code == 200
    assert repeated.status_code == 200
    assert sum(entry.points for entry in purchases.ledger.entries["lucia"]) == 550


def test_an_unsigned_notification_is_rejected_without_credit() -> None:
    purchases, provider = _approved_purchase()

    response = _notify(_client(purchases, provider), signature="ts=1,v1=forged")

    assert response.status_code == 401
    assert response.json()["type"].endswith("/invalid_signature")
    assert purchases.ledger.entries == {}


def test_a_notification_without_payment_id_is_rejected() -> None:
    purchases, provider = _approved_purchase()

    response = _client(purchases, provider).post(f"{WEBHOOK_PATH}?type=payment")

    assert response.status_code == 401


def test_other_topics_are_acknowledged_without_processing() -> None:
    purchases, provider = _approved_purchase()

    response = _notify(_client(purchases, provider), topic="merchant_order")

    assert response.status_code == 200
    assert purchases.ledger.entries == {}


def test_an_unavailable_provider_asks_mercadopago_to_retry() -> None:
    purchases, provider = _approved_purchase()
    provider.unavailable = True

    response = _notify(_client(purchases, provider))

    assert response.status_code == 502
