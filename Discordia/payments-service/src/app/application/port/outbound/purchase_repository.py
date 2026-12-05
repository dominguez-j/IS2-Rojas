from typing import Protocol
from uuid import UUID

from app.application.model.purchase import PointPurchase


class PurchaseRepository(Protocol):
    """Persistencia de compras y de su acreditación en el libro de puntos."""

    async def create_if_absent(self, purchase: PointPurchase) -> tuple[PointPurchase, bool]:
        """Guarda la compra salvo que el usuario ya haya usado esa clave de idempotencia.

        Devuelve la compra vigente para `(username, idempotency_key)` y si se creó ahora.
        """
        ...

    async def find(self, purchase_id: UUID) -> PointPurchase | None: ...

    async def attach_checkout(self, purchase_id: UUID, checkout_url: str) -> None: ...

    async def approve(self, purchase_id: UUID, payment_id: str) -> bool:
        """Aprueba la compra y acredita sus puntos en una misma transacción.

        Devuelve `False` si ya estaba aprobada: los puntos nunca se acreditan dos veces.
        """
        ...

    async def reject(self, purchase_id: UUID, payment_id: str) -> bool:
        """Marca la compra como rechazada salvo que ya esté aprobada."""
        ...

    async def start_refund(self, purchase_id: UUID) -> str:
        """Descuenta los puntos de una compra aprobada y la pasa a `refund_pending`.

        Devuelve `REFUND_STARTED`, `REFUND_NOT_APPROVED` si la compra no está aprobada, o
        `REFUND_POINTS_SPENT` si el saldo del usuario no alcanza para devolver sus puntos.
        """
        ...

    async def complete_refund(self, purchase_id: UUID) -> bool:
        """Pasa a `refunded` una compra en `refund_pending`."""
        ...

    async def cancel_refund(self, purchase_id: UUID) -> bool:
        """Compensa un reembolso rechazado: devuelve los puntos y vuelve la compra a `approved`."""
        ...
