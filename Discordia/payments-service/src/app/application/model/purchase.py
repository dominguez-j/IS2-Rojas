from dataclasses import dataclass
from datetime import datetime, timedelta
from typing import Literal
from uuid import UUID

# Adónde vuelve el usuario al terminar el checkout del proveedor.
CheckoutReturn = Literal["web", "app"]

PURCHASE_PENDING = "pending"
PURCHASE_APPROVED = "approved"
PURCHASE_REJECTED = "rejected"
# Se pidió el reembolso: los puntos ya se descontaron y falta que el proveedor lo confirme.
PURCHASE_REFUND_PENDING = "refund_pending"
PURCHASE_REFUNDED = "refunded"

# Plazo para pedir el reembolso, contado desde la compra. Siempre se devuelve el total.
REFUND_WINDOW = timedelta(days=7)

PAYMENT_APPROVED = "approved"
# Estados de Mercado Pago que cierran el intento sin cobro. El resto (`pending`, `in_process`,
# `authorized`) todavía puede terminar aprobado, así que no cambian la compra.
PAYMENT_FAILED = frozenset({"rejected", "cancelled"})
PAYMENT_REFUNDED = "refunded"

REFUND_APPROVED = "approved"
# Estados de un reembolso que cierran el intento sin devolver la plata; el resto (`in_process`,
# `authorized`) todavía puede aprobarse y lo confirma la notificación del pago `refunded`.
REFUND_FAILED = frozenset({"rejected", "cancelled"})

# Resultado de reservar los puntos de un reembolso.
REFUND_STARTED = "started"
REFUND_NOT_APPROVED = "not_approved"
REFUND_POINTS_SPENT = "points_spent"


@dataclass(frozen=True, slots=True)
class PointPurchase:
    """Compra de un paquete; puntos y precio son una copia del paquete al momento de comprar.

    `rejected` no es terminal: en el checkout el usuario puede reintentar con otro medio de pago
    y un pago posterior aprobado acredita la misma compra. Una compra `approved` solo sale de ese
    estado por un reembolso (`refund_pending` y luego `refunded`, o de vuelta a `approved` si el
    proveedor lo rechaza).
    """

    id: UUID
    username: str
    idempotency_key: str
    package_id: str
    points: int
    price_cents: int
    currency: str
    status: str
    checkout_url: str | None
    created_at: datetime
    provider_payment_id: str | None = None


@dataclass(frozen=True, slots=True)
class ProviderPayment:
    """Pago tal como lo informa la API del proveedor, la única fuente confiable del resultado."""

    id: str
    status: str
    external_reference: str | None
    amount_cents: int
    currency: str


@dataclass(frozen=True, slots=True)
class ProviderRefund:
    id: str
    status: str
