from datetime import UTC, datetime, timedelta

import pytest

from app.application.errors import (
    PointsAlreadySpentError,
    PurchaseNotFoundError,
    RefundNotAllowedError,
    RefundWindowExpiredError,
)
from app.application.model.purchase import (
    PURCHASE_APPROVED,
    PURCHASE_PENDING,
    PURCHASE_REFUND_PENDING,
    PURCHASE_REFUNDED,
    PointPurchase,
)
from app.application.service.purchases import (
    OUTCOME_IGNORED,
    OUTCOME_REFUNDED,
    ProcessPaymentNotificationService,
    RequestRefundService,
)
from tests.support import (
    FakePaymentProvider,
    FakePurchaseRepository,
    ledger_entry,
    point_purchase,
    provider_payment,
)

NOW = datetime(2026, 11, 24, 12, 0, tzinfo=UTC)


def _approved(
    purchases: FakePurchaseRepository, *, points: int = 100, days_ago: float = 1
) -> PointPurchase:
    purchase = point_purchase(
        points=points,
        status=PURCHASE_APPROVED,
        created_at=NOW - timedelta(days=days_ago),
        provider_payment_id="pay-1",
    )
    purchases.seed(purchase)
    purchases.ledger.seed(purchase.username, ledger_entry(points))
    return purchase


def _service(
    purchases: FakePurchaseRepository, provider: FakePaymentProvider
) -> RequestRefundService:
    return RequestRefundService(purchases, provider, now=lambda: NOW)


async def test_an_approved_refund_takes_the_points_back() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)

    refunded = await _service(purchases, provider).execute(purchase.id, "lucia")

    assert refunded.status == PURCHASE_REFUNDED
    assert provider.refunds == [("pay-1", f"refund-{purchase.id}")]
    assert await purchases.ledger.balance_of("lucia") == 0


async def test_a_refund_in_process_stays_pending_without_the_points() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    provider.refund_status = "in_process"
    purchase = _approved(purchases)

    pending = await _service(purchases, provider).execute(purchase.id, "lucia")

    assert pending.status == PURCHASE_REFUND_PENDING
    assert await purchases.ledger.balance_of("lucia") == 0


async def test_a_refund_rejected_by_the_provider_gives_the_points_back() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    provider.refund_status = None
    purchase = _approved(purchases)

    result = await _service(purchases, provider).execute(purchase.id, "lucia")

    assert result.status == PURCHASE_APPROVED
    assert await purchases.ledger.balance_of("lucia") == 100
    reasons = [entry.reason for entry in purchases.ledger.entries["lucia"]]
    assert reasons == ["purchase", "refund", "refund_reverted"]


async def test_an_unknown_refund_outcome_keeps_the_purchase_pending() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    provider.unavailable = True
    purchase = _approved(purchases)

    result = await _service(purchases, provider).execute(purchase.id, "lucia")

    assert result.status == PURCHASE_REFUND_PENDING
    assert await purchases.ledger.balance_of("lucia") == 0


async def test_asking_again_retries_a_pending_refund_with_the_same_key() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    provider.unavailable = True
    purchase = _approved(purchases)
    service = _service(purchases, provider)
    await service.execute(purchase.id, "lucia")

    provider.unavailable = False
    result = await service.execute(purchase.id, "lucia")

    assert result.status == PURCHASE_REFUNDED
    assert provider.refunds == [("pay-1", f"refund-{purchase.id}")]
    assert await purchases.ledger.balance_of("lucia") == 0


async def test_a_refunded_purchase_is_not_refunded_twice() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)
    service = _service(purchases, provider)
    await service.execute(purchase.id, "lucia")

    again = await service.execute(purchase.id, "lucia")

    assert again.status == PURCHASE_REFUNDED
    assert len(provider.refunds) == 1


async def test_spent_points_cannot_be_refunded() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)
    purchases.ledger.seed("lucia", ledger_entry(-30, reason="spend"))

    with pytest.raises(PointsAlreadySpentError):
        await _service(purchases, provider).execute(purchase.id, "lucia")

    assert purchases.purchases[purchase.id].status == PURCHASE_APPROVED
    assert provider.refunds == []


async def test_the_refund_window_is_seven_days() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    on_time = _approved(purchases, days_ago=6.9)
    late = _approved(purchases, days_ago=7.1)
    service = _service(purchases, provider)

    assert (await service.execute(on_time.id, "lucia")).status == PURCHASE_REFUNDED
    with pytest.raises(RefundWindowExpiredError):
        await service.execute(late.id, "lucia")


async def test_only_approved_purchases_can_be_refunded() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase(status=PURCHASE_PENDING)
    purchases.seed(purchase)

    with pytest.raises(RefundNotAllowedError):
        await _service(purchases, provider).execute(purchase.id, "lucia")


async def test_another_users_purchase_is_not_found() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)

    with pytest.raises(PurchaseNotFoundError):
        await _service(purchases, provider).execute(purchase.id, "martin")


async def test_the_refunded_payment_notification_confirms_a_pending_refund() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    provider.refund_status = "in_process"
    purchase = _approved(purchases)
    await _service(purchases, provider).execute(purchase.id, "lucia")
    provider.payments["pay-1"] = provider_payment(purchase, payment_id="pay-1", status="refunded")
    notifications = ProcessPaymentNotificationService(purchases, provider)

    assert await notifications.execute("pay-1") == OUTCOME_REFUNDED
    assert purchases.purchases[purchase.id].status == PURCHASE_REFUNDED
    assert await notifications.execute("pay-1") == OUTCOME_IGNORED


async def test_a_refund_made_outside_the_app_is_ignored() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)
    provider.payments["pay-1"] = provider_payment(purchase, payment_id="pay-1", status="refunded")

    outcome = await ProcessPaymentNotificationService(purchases, provider).execute("pay-1")

    assert outcome == OUTCOME_IGNORED
    assert purchases.purchases[purchase.id].status == PURCHASE_APPROVED


async def test_a_repeated_approval_does_not_undo_a_refund() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = _approved(purchases)
    await _service(purchases, provider).execute(purchase.id, "lucia")
    provider.payments["pay-1"] = provider_payment(purchase, payment_id="pay-1")

    await ProcessPaymentNotificationService(purchases, provider).execute("pay-1")

    assert purchases.purchases[purchase.id].status == PURCHASE_REFUNDED
    assert await purchases.ledger.balance_of("lucia") == 0
