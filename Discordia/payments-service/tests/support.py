"""Helpers y dobles de prueba compartidos por la suite de pagos."""

import hashlib
import hmac
from dataclasses import replace
from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from jose import jwt

from app.adapter.inbound.web.dependencies import PaymentsDependencies
from app.adapter.inbound.web.mercadopago_signature import MercadoPagoSignatureVerifier
from app.application.errors import PaymentProviderError, PaymentProviderRejectedError
from app.application.model.points import LedgerEntry, PointPackage
from app.application.model.purchase import (
    PURCHASE_APPROVED,
    PURCHASE_PENDING,
    PURCHASE_REFUND_PENDING,
    PURCHASE_REFUNDED,
    PURCHASE_REJECTED,
    REFUND_NOT_APPROVED,
    REFUND_POINTS_SPENT,
    REFUND_STARTED,
    PointPurchase,
    ProviderPayment,
    ProviderRefund,
)
from app.application.service.points import (
    GetPointsBalanceService,
    ListPointPackagesService,
    ListPointsHistoryService,
)
from app.application.service.purchases import (
    CreatePurchaseService,
    GetPurchaseService,
    ProcessPaymentNotificationService,
    RequestRefundService,
)
from app.core.security import AccessTokenVerifier

TEST_JWT_SECRET = "test-jwt-secret-change-me-32bytes-0001"
TEST_JWT_ISSUER = "https://gateway.test"
TEST_WEBHOOK_SECRET = "test-mercadopago-webhook-secret"


def access_token(
    username: str = "lucia",
    *,
    secret: str = TEST_JWT_SECRET,
    issuer: str = TEST_JWT_ISSUER,
    expires_in: int = 900,
) -> str:
    now = datetime.now(UTC)
    return jwt.encode(
        {
            "sub": username,
            "iss": issuer,
            "iat": now,
            "exp": now + timedelta(seconds=expires_in),
            "sid": str(uuid4()),
        },
        secret,
        algorithm="HS256",
    )


def point_package(package_id: str = "points-100", points: int = 100) -> PointPackage:
    return PointPackage(id=package_id, points=points, price_cents=100000, currency="ARS")


def ledger_entry(
    points: int = 100,
    *,
    reason: str = "purchase",
    package_id: str | None = "points-100",
    created_at: datetime | None = None,
) -> LedgerEntry:
    return LedgerEntry(
        id=uuid4(),
        points=points,
        reason=reason,
        package_id=package_id,
        created_at=created_at or datetime.now(UTC),
    )


class FakePointPackageRepository:
    def __init__(self, packages: list[PointPackage] | None = None) -> None:
        self.packages = packages or []

    async def list_active(self) -> list[PointPackage]:
        return list(self.packages)

    async def find_active(self, package_id: str) -> PointPackage | None:
        return next((package for package in self.packages if package.id == package_id), None)


class FakePointsLedgerRepository:
    """Guarda los movimientos por usuario, como el libro real: el saldo es la suma."""

    def __init__(self) -> None:
        self.entries: dict[str, list[LedgerEntry]] = {}

    def seed(self, username: str, *entries: LedgerEntry) -> None:
        self.entries.setdefault(username, []).extend(entries)

    async def balance_of(self, username: str) -> int:
        return sum(entry.points for entry in self.entries.get(username, []))

    async def history_of(self, username: str, *, limit: int) -> list[LedgerEntry]:
        entries = sorted(
            self.entries.get(username, []), key=lambda entry: entry.created_at, reverse=True
        )
        return entries[:limit]


def point_purchase(
    *,
    username: str = "lucia",
    package_id: str = "points-100",
    points: int = 100,
    status: str = PURCHASE_PENDING,
    checkout_url: str | None = "https://checkout.test/pref-1",
    created_at: datetime | None = None,
    provider_payment_id: str | None = None,
) -> PointPurchase:
    return PointPurchase(
        id=uuid4(),
        username=username,
        idempotency_key=f"key-{uuid4()}",
        package_id=package_id,
        points=points,
        price_cents=100000,
        currency="ARS",
        status=status,
        checkout_url=checkout_url,
        created_at=created_at or datetime.now(UTC),
        provider_payment_id=provider_payment_id,
    )


def provider_payment(
    purchase: PointPurchase,
    *,
    payment_id: str = "1234567890",
    status: str = "approved",
    amount_cents: int | None = None,
    currency: str | None = None,
) -> ProviderPayment:
    return ProviderPayment(
        id=payment_id,
        status=status,
        external_reference=str(purchase.id),
        amount_cents=purchase.price_cents if amount_cents is None else amount_cents,
        currency=currency or purchase.currency,
    )


class FakePurchaseRepository:
    """Compras en memoria; al aprobar acredita en el libro falso, como la transacción real."""

    def __init__(self, ledger: FakePointsLedgerRepository | None = None) -> None:
        self.ledger = ledger or FakePointsLedgerRepository()
        self.purchases: dict[UUID, PointPurchase] = {}

    def seed(self, purchase: PointPurchase) -> None:
        self.purchases[purchase.id] = purchase

    async def create_if_absent(self, purchase: PointPurchase) -> tuple[PointPurchase, bool]:
        for existing in self.purchases.values():
            if (existing.username, existing.idempotency_key) == (
                purchase.username,
                purchase.idempotency_key,
            ):
                return existing, False
        self.purchases[purchase.id] = purchase
        return purchase, True

    async def find(self, purchase_id: UUID) -> PointPurchase | None:
        return self.purchases.get(purchase_id)

    async def attach_checkout(self, purchase_id: UUID, checkout_url: str) -> None:
        self.purchases[purchase_id] = replace(
            self.purchases[purchase_id], checkout_url=checkout_url
        )

    async def approve(self, purchase_id: UUID, payment_id: str) -> bool:
        purchase = self.purchases.get(purchase_id)
        if purchase is None or purchase.status not in (PURCHASE_PENDING, PURCHASE_REJECTED):
            return False
        self.purchases[purchase_id] = replace(
            purchase, status=PURCHASE_APPROVED, provider_payment_id=payment_id
        )
        self.ledger.seed(
            purchase.username, ledger_entry(purchase.points, package_id=purchase.package_id)
        )
        return True

    async def reject(self, purchase_id: UUID, payment_id: str) -> bool:
        purchase = self.purchases.get(purchase_id)
        if purchase is None or purchase.status == PURCHASE_APPROVED:
            return False
        self.purchases[purchase_id] = replace(purchase, status=PURCHASE_REJECTED)
        return True

    async def start_refund(self, purchase_id: UUID) -> str:
        purchase = self.purchases.get(purchase_id)
        if purchase is None or purchase.status != PURCHASE_APPROVED:
            return REFUND_NOT_APPROVED
        if await self.ledger.balance_of(purchase.username) < purchase.points:
            return REFUND_POINTS_SPENT
        self.purchases[purchase_id] = replace(purchase, status=PURCHASE_REFUND_PENDING)
        self.ledger.seed(purchase.username, ledger_entry(-purchase.points, reason="refund"))
        return REFUND_STARTED

    async def complete_refund(self, purchase_id: UUID) -> bool:
        purchase = self.purchases.get(purchase_id)
        if purchase is None or purchase.status != PURCHASE_REFUND_PENDING:
            return False
        self.purchases[purchase_id] = replace(purchase, status=PURCHASE_REFUNDED)
        return True

    async def cancel_refund(self, purchase_id: UUID) -> bool:
        purchase = self.purchases.get(purchase_id)
        if purchase is None or purchase.status != PURCHASE_REFUND_PENDING:
            return False
        self.purchases[purchase_id] = replace(purchase, status=PURCHASE_APPROVED)
        self.ledger.seed(purchase.username, ledger_entry(purchase.points, reason="refund_reverted"))
        return True


class FakePaymentProvider:
    def __init__(self) -> None:
        self.payments: dict[str, ProviderPayment] = {}
        self.checkouts: list[UUID] = []
        self.returns: list[str] = []
        self.unavailable = False
        # Estado que devuelve el próximo reembolso, o `None` para que el proveedor lo rechace.
        self.refund_status: str | None = "approved"
        self.refunds: list[tuple[str, str]] = []

    async def create_checkout(self, purchase: PointPurchase, *, return_to: str = "web") -> str:
        if self.unavailable:
            raise PaymentProviderError("Proveedor caído")
        self.checkouts.append(purchase.id)
        self.returns.append(return_to)
        return f"https://checkout.test/{purchase.id}"

    async def get_payment(self, payment_id: str) -> ProviderPayment:
        if self.unavailable:
            raise PaymentProviderError("Proveedor caído")
        return self.payments[payment_id]

    async def refund_payment(self, payment_id: str, *, idempotency_key: str) -> ProviderRefund:
        if self.unavailable:
            raise PaymentProviderError("Proveedor caído")
        if self.refund_status is None:
            raise PaymentProviderRejectedError("Reembolso rechazado")
        self.refunds.append((payment_id, idempotency_key))
        return ProviderRefund(id=f"refund-{len(self.refunds)}", status=self.refund_status)


def webhook_signature(data_id: str, request_id: str, *, secret: str = TEST_WEBHOOK_SECRET) -> str:
    timestamp = "1742505638683"
    manifest = f"id:{data_id.lower()};request-id:{request_id};ts:{timestamp};"
    digest = hmac.new(secret.encode(), manifest.encode(), hashlib.sha256).hexdigest()
    return f"ts={timestamp},v1={digest}"


def payments_dependencies(
    *,
    packages: FakePointPackageRepository | None = None,
    ledger: FakePointsLedgerRepository | None = None,
    purchases: FakePurchaseRepository | None = None,
    provider: FakePaymentProvider | None = None,
) -> PaymentsDependencies:
    ledger = ledger or FakePointsLedgerRepository()
    packages = packages or FakePointPackageRepository()
    purchases = purchases or FakePurchaseRepository(ledger)
    provider = provider or FakePaymentProvider()
    return PaymentsDependencies(
        list_point_packages=ListPointPackagesService(packages),
        get_points_balance=GetPointsBalanceService(ledger),
        list_points_history=ListPointsHistoryService(ledger, default_limit=50, max_limit=100),
        create_purchase=CreatePurchaseService(packages, purchases, provider),
        get_purchase=GetPurchaseService(purchases),
        request_refund=RequestRefundService(purchases, provider),
        process_payment_notification=ProcessPaymentNotificationService(purchases, provider),
        token_verifier=AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER),
        webhook_signature_verifier=MercadoPagoSignatureVerifier(TEST_WEBHOOK_SECRET),
    )
