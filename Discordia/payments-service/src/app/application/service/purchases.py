from collections.abc import Callable
from dataclasses import replace
from datetime import UTC, datetime
from uuid import UUID, uuid4

from app.application.errors import (
    IdempotencyKeyConflictError,
    PackageNotFoundError,
    PaymentProviderError,
    PaymentProviderRejectedError,
    PointsAlreadySpentError,
    PurchaseNotFoundError,
    RefundNotAllowedError,
    RefundWindowExpiredError,
)
from app.application.model.purchase import (
    PAYMENT_APPROVED,
    PAYMENT_FAILED,
    PAYMENT_REFUNDED,
    PURCHASE_APPROVED,
    PURCHASE_PENDING,
    PURCHASE_REFUND_PENDING,
    PURCHASE_REFUNDED,
    REFUND_APPROVED,
    REFUND_FAILED,
    REFUND_POINTS_SPENT,
    REFUND_STARTED,
    REFUND_WINDOW,
    PointPurchase,
)
from app.application.port.inbound.points import CreatePurchaseCommand, CreatePurchaseResult
from app.application.port.outbound.payment_provider import PaymentProvider
from app.application.port.outbound.points_repository import PointPackageRepository
from app.application.port.outbound.purchase_repository import PurchaseRepository
from app.core.logging import get_logger

log = get_logger()

OUTCOME_CREDITED = "credited"
OUTCOME_ALREADY_CREDITED = "already_credited"
OUTCOME_REJECTED = "rejected"
OUTCOME_IGNORED = "ignored"
OUTCOME_REFUNDED = "refunded"


class CreatePurchaseService:
    """Registra la compra con el precio del catálogo y abre el checkout del proveedor.

    La compra se guarda antes de llamar al proveedor: si esa llamada falla, reintentar con la
    misma clave de idempotencia reutiliza la compra y vuelve a pedir solo el checkout.
    """

    def __init__(
        self,
        packages: PointPackageRepository,
        purchases: PurchaseRepository,
        provider: PaymentProvider,
    ) -> None:
        self._packages = packages
        self._purchases = purchases
        self._provider = provider

    async def execute(self, command: CreatePurchaseCommand) -> CreatePurchaseResult:
        package = await self._packages.find_active(command.package_id)
        if package is None:
            raise PackageNotFoundError("El paquete no existe o no está a la venta")

        purchase, created = await self._purchases.create_if_absent(
            PointPurchase(
                id=uuid4(),
                username=command.username,
                idempotency_key=command.idempotency_key,
                package_id=package.id,
                points=package.points,
                price_cents=package.price_cents,
                currency=package.currency,
                status=PURCHASE_PENDING,
                checkout_url=None,
                created_at=datetime.now(UTC),
            )
        )
        if purchase.package_id != command.package_id:
            raise IdempotencyKeyConflictError(
                "La clave de idempotencia ya se usó para comprar otro paquete"
            )

        if purchase.checkout_url is None and purchase.status == PURCHASE_PENDING:
            checkout_url = await self._provider.create_checkout(
                purchase, return_to=command.return_to
            )
            await self._purchases.attach_checkout(purchase.id, checkout_url)
            purchase = replace(purchase, checkout_url=checkout_url)
        return CreatePurchaseResult(purchase=purchase, created=created)


class GetPurchaseService:
    def __init__(self, purchases: PurchaseRepository) -> None:
        self._purchases = purchases

    async def execute(self, purchase_id: UUID, username: str) -> PointPurchase:
        return await _own_purchase(self._purchases, purchase_id, username)


class RequestRefundService:
    """Reembolsa el total de una compra propia como una saga de dos pasos.

    1. Descuenta los puntos (en nuestra base): si el usuario ya los gastó, no hay reembolso.
    2. Pide la devolución a Mercado Pago. Si la rechaza, se compensa el paso 1 devolviendo los
       puntos. Si no se sabe qué pasó (timeout), la compra queda en `refund_pending`: la
       resuelve la notificación del pago `refunded`, o un nuevo pedido, que reintenta con la
       misma clave de idempotencia y no puede devolver la plata dos veces.

    El orden importa: al revés, un fallo después de devolver la plata dejaría al usuario con la
    plata y los puntos.
    """

    def __init__(
        self,
        purchases: PurchaseRepository,
        provider: PaymentProvider,
        *,
        now: Callable[[], datetime] = lambda: datetime.now(UTC),
    ) -> None:
        self._purchases = purchases
        self._provider = provider
        self._now = now

    async def execute(self, purchase_id: UUID, username: str) -> PointPurchase:
        purchase = await _own_purchase(self._purchases, purchase_id, username)
        if purchase.status == PURCHASE_REFUNDED:
            return purchase
        if purchase.status == PURCHASE_APPROVED:
            if self._now() - purchase.created_at > REFUND_WINDOW:
                raise RefundWindowExpiredError(
                    "Pasaron más de 7 días desde la compra: ya no se puede reembolsar"
                )
            started = await self._purchases.start_refund(purchase.id)
            if started == REFUND_POINTS_SPENT:
                raise PointsAlreadySpentError(
                    "Ya usaste los puntos de esta compra: no se puede reembolsar"
                )
            if started != REFUND_STARTED:
                # Otro pedido simultáneo ganó la carrera: se responde con lo que dejó.
                return await _own_purchase(self._purchases, purchase_id, username)
        elif purchase.status != PURCHASE_REFUND_PENDING:
            raise RefundNotAllowedError("Solo se puede reembolsar una compra aprobada")

        if purchase.provider_payment_id is None:
            raise RefundNotAllowedError("La compra no tiene un pago asociado")
        await self._refund(purchase.id, purchase.provider_payment_id)
        return await _own_purchase(self._purchases, purchase_id, username)

    async def _refund(self, purchase_id: UUID, payment_id: str) -> None:
        try:
            refund = await self._provider.refund_payment(
                payment_id, idempotency_key=f"refund-{purchase_id}"
            )
        except PaymentProviderRejectedError:
            log.warning("refund_rejected_by_provider", purchase_id=str(purchase_id))
            await self._purchases.cancel_refund(purchase_id)
            return
        except PaymentProviderError:
            log.error("refund_outcome_unknown", purchase_id=str(purchase_id), exc_info=True)
            return

        if refund.status == REFUND_APPROVED:
            await self._purchases.complete_refund(purchase_id)
        elif refund.status in REFUND_FAILED:
            await self._purchases.cancel_refund(purchase_id)


class ProcessPaymentNotificationService:
    """Aplica a la compra el resultado de un pago consultado a la API del proveedor.

    La notificación solo trae el id del pago: estado, monto y compra se leen del proveedor,
    nunca del cuerpo recibido. Es idempotente, porque el proveedor reintenta y puede notificar
    el mismo pago varias veces.
    """

    def __init__(self, purchases: PurchaseRepository, provider: PaymentProvider) -> None:
        self._purchases = purchases
        self._provider = provider

    async def execute(self, payment_id: str) -> str:
        payment = await self._provider.get_payment(payment_id)
        purchase = await self._purchase_of(payment.external_reference)
        if purchase is None:
            log.warning("payment_without_purchase", payment_id=payment.id)
            return OUTCOME_IGNORED

        if payment.status == PAYMENT_APPROVED:
            if (payment.amount_cents, payment.currency) != (
                purchase.price_cents,
                purchase.currency,
            ):
                log.error(
                    "payment_amount_mismatch",
                    payment_id=payment.id,
                    purchase_id=str(purchase.id),
                )
                return OUTCOME_IGNORED
            credited = await self._purchases.approve(purchase.id, payment.id)
            return OUTCOME_CREDITED if credited else OUTCOME_ALREADY_CREDITED

        if payment.status in PAYMENT_FAILED:
            rejected = await self._purchases.reject(purchase.id, payment.id)
            return OUTCOME_REJECTED if rejected else OUTCOME_IGNORED

        if payment.status == PAYMENT_REFUNDED:
            if await self._purchases.complete_refund(purchase.id):
                return OUTCOME_REFUNDED
            # Ya estaba confirmado, o se devolvió desde el panel de Mercado Pago sin pasar por
            # la app: en ese caso los puntos siguen acreditados y hay que revisarlo a mano.
            if purchase.status != PURCHASE_REFUNDED:
                log.warning(
                    "refund_without_request",
                    payment_id=payment.id,
                    purchase_id=str(purchase.id),
                )
            return OUTCOME_IGNORED

        return OUTCOME_IGNORED

    async def _purchase_of(self, external_reference: str | None) -> PointPurchase | None:
        try:
            purchase_id = UUID(str(external_reference))
        except ValueError:
            return None
        return await self._purchases.find(purchase_id)


async def _own_purchase(
    purchases: PurchaseRepository, purchase_id: UUID, username: str
) -> PointPurchase:
    purchase = await purchases.find(purchase_id)
    # Una compra ajena responde igual que una inexistente, para no revelar que existe.
    if purchase is None or purchase.username != username:
        raise PurchaseNotFoundError("La compra no existe")
    return purchase
