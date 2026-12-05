from dataclasses import dataclass
from datetime import datetime
from uuid import UUID


@dataclass(frozen=True, slots=True)
class PointPackage:
    """Paquete de puntos a la venta; el precio está en centavos de `currency`."""

    id: str
    points: int
    price_cents: int
    currency: str


@dataclass(frozen=True, slots=True)
class LedgerEntry:
    """Movimiento del saldo: positivo acredita, negativo debita."""

    id: UUID
    points: int
    reason: str
    package_id: str | None
    created_at: datetime
    purchase_id: UUID | None = None
    # Hasta cuándo se puede reembolsar la compra que acreditó este movimiento; `None` si no se
    # puede (no es una acreditación por compra, o la compra ya se reembolsó o está en curso).
    refundable_until: datetime | None = None
