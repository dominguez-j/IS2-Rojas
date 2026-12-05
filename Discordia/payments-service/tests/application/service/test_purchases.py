from dataclasses import replace

import pytest

from app.application.errors import (
    IdempotencyKeyConflictError,
    PackageNotFoundError,
    PaymentProviderError,
    PurchaseNotFoundError,
)
from app.application.model.purchase import PURCHASE_APPROVED, PURCHASE_REJECTED
from app.application.port.inbound.points import CreatePurchaseCommand
from app.application.service.purchases import (
    OUTCOME_ALREADY_CREDITED,
    OUTCOME_CREDITED,
    OUTCOME_IGNORED,
    OUTCOME_REJECTED,
    CreatePurchaseService,
    GetPurchaseService,
    ProcessPaymentNotificationService,
)
from tests.support import (
    FakePaymentProvider,
    FakePointPackageRepository,
    FakePurchaseRepository,
    point_package,
    point_purchase,
    provider_payment,
)

KEY = "idem-key-0001"


def _create(
    purchases: FakePurchaseRepository, provider: FakePaymentProvider
) -> CreatePurchaseService:
    packages = FakePointPackageRepository(
        [point_package("points-100", 100), point_package("points-550", 550)]
    )
    return CreatePurchaseService(packages, purchases, provider)


async def test_creates_a_pending_purchase_with_the_catalog_price_and_a_checkout() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()

    result = await _create(purchases, provider).execute(
        CreatePurchaseCommand(username="lucia", package_id="points-550", idempotency_key=KEY)
    )

    assert result.created is True
    assert result.purchase.status == "pending"
    assert (result.purchase.points, result.purchase.price_cents) == (550, 100000)
    assert result.purchase.checkout_url == f"https://checkout.test/{result.purchase.id}"
    assert purchases.purchases[result.purchase.id].checkout_url == result.purchase.checkout_url


async def test_repeating_the_request_with_the_same_key_returns_the_same_purchase() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    service = _create(purchases, provider)
    command = CreatePurchaseCommand(username="lucia", package_id="points-100", idempotency_key=KEY)

    first = await service.execute(command)
    second = await service.execute(command)

    assert second.created is False
    assert second.purchase.id == first.purchase.id
    assert len(purchases.purchases) == 1
    assert provider.checkouts == [first.purchase.id]


async def test_reusing_a_key_for_another_package_is_a_conflict() -> None:
    service = _create(FakePurchaseRepository(), FakePaymentProvider())
    await service.execute(
        CreatePurchaseCommand(username="lucia", package_id="points-100", idempotency_key=KEY)
    )

    with pytest.raises(IdempotencyKeyConflictError):
        await service.execute(
            CreatePurchaseCommand(username="lucia", package_id="points-550", idempotency_key=KEY)
        )


async def test_an_unknown_package_cannot_be_bought() -> None:
    with pytest.raises(PackageNotFoundError):
        await _create(FakePurchaseRepository(), FakePaymentProvider()).execute(
            CreatePurchaseCommand(username="lucia", package_id="points-9999", idempotency_key=KEY)
        )


async def test_a_retry_after_the_provider_failed_only_requests_the_checkout_again() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    service = _create(purchases, provider)
    command = CreatePurchaseCommand(username="lucia", package_id="points-100", idempotency_key=KEY)
    provider.unavailable = True
    with pytest.raises(PaymentProviderError):
        await service.execute(command)

    provider.unavailable = False
    result = await service.execute(command)

    assert len(purchases.purchases) == 1
    assert result.purchase.checkout_url is not None


async def test_a_purchase_of_another_user_is_not_found() -> None:
    purchases = FakePurchaseRepository()
    purchase = point_purchase(username="mateo")
    purchases.seed(purchase)

    with pytest.raises(PurchaseNotFoundError):
        await GetPurchaseService(purchases).execute(purchase.id, "lucia")
    assert await GetPurchaseService(purchases).execute(purchase.id, "mateo") == purchase


def _process(
    purchases: FakePurchaseRepository, provider: FakePaymentProvider
) -> ProcessPaymentNotificationService:
    return ProcessPaymentNotificationService(purchases, provider)


async def test_an_approved_payment_credits_the_points_exactly_once() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase(points=550)
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(purchase, payment_id="1")
    service = _process(purchases, provider)

    assert await service.execute("1") == OUTCOME_CREDITED
    assert await service.execute("1") == OUTCOME_ALREADY_CREDITED

    assert purchases.purchases[purchase.id].status == PURCHASE_APPROVED
    assert await purchases.ledger.balance_of("lucia") == 550


async def test_a_rejected_payment_does_not_credit_points() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase()
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(purchase, payment_id="1", status="rejected")

    assert await _process(purchases, provider).execute("1") == OUTCOME_REJECTED

    assert purchases.purchases[purchase.id].status == PURCHASE_REJECTED
    assert await purchases.ledger.balance_of("lucia") == 0


async def test_an_approved_retry_after_a_rejection_credits_the_purchase() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase()
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(purchase, payment_id="1", status="rejected")
    provider.payments["2"] = provider_payment(purchase, payment_id="2")
    service = _process(purchases, provider)

    await service.execute("1")
    assert await service.execute("2") == OUTCOME_CREDITED

    assert await purchases.ledger.balance_of("lucia") == 100


async def test_a_rejection_after_the_approval_does_not_undo_it() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase()
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(purchase, payment_id="1")
    provider.payments["2"] = provider_payment(purchase, payment_id="2", status="rejected")
    service = _process(purchases, provider)

    await service.execute("1")
    assert await service.execute("2") == OUTCOME_IGNORED

    assert purchases.purchases[purchase.id].status == PURCHASE_APPROVED


@pytest.mark.parametrize(
    ("amount_cents", "currency"), [(1, "ARS"), (100000, "USD")], ids=["amount", "currency"]
)
async def test_an_approved_payment_that_does_not_match_the_price_is_not_credited(
    amount_cents: int, currency: str
) -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase()
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(
        purchase, payment_id="1", amount_cents=amount_cents, currency=currency
    )

    assert await _process(purchases, provider).execute("1") == OUTCOME_IGNORED
    assert await purchases.ledger.balance_of("lucia") == 0


@pytest.mark.parametrize("reference", [None, "not-a-uuid", "00000000-0000-0000-0000-000000000000"])
async def test_a_payment_without_a_known_purchase_is_ignored(reference: str | None) -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    payment = provider_payment(point_purchase(), payment_id="1")
    provider.payments["1"] = replace(payment, external_reference=reference)

    assert await _process(purchases, provider).execute("1") == OUTCOME_IGNORED


async def test_an_in_process_payment_leaves_the_purchase_pending() -> None:
    purchases, provider = FakePurchaseRepository(), FakePaymentProvider()
    purchase = point_purchase()
    purchases.seed(purchase)
    provider.payments["1"] = provider_payment(purchase, payment_id="1", status="in_process")

    assert await _process(purchases, provider).execute("1") == OUTCOME_IGNORED
    assert purchases.purchases[purchase.id].status == "pending"
