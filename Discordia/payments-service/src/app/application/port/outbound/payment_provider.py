from typing import Protocol

from app.application.model.purchase import (
    CheckoutReturn,
    PointPurchase,
    ProviderPayment,
    ProviderRefund,
)


class PaymentProvider(Protocol):
    """Proveedor de pagos externo; la implementación habla con Mercado Pago."""

    async def create_checkout(
        self, purchase: PointPurchase, *, return_to: CheckoutReturn = "web"
    ) -> str:
        """Crea el checkout de la compra y devuelve la URL a la que se redirige al usuario.

        `return_to` elige adónde vuelve el usuario al terminar: la web o la app mobile.
        """
        ...

    async def get_payment(self, payment_id: str) -> ProviderPayment: ...

    async def refund_payment(self, payment_id: str, *, idempotency_key: str) -> ProviderRefund:
        """Devuelve el total del pago.

        Lanza `PaymentProviderRejectedError` si el proveedor lo rechaza y `PaymentProviderError`
        si no se sabe qué pasó (timeout o error del proveedor): ahí puede haberse hecho igual.
        """
        ...
