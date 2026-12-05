"""Cliente de la API de Mercado Pago (Checkout Pro)."""

from decimal import Decimal, InvalidOperation

import httpx

from app.application.errors import PaymentProviderError, PaymentProviderRejectedError
from app.application.model.purchase import (
    CheckoutReturn,
    PointPurchase,
    ProviderPayment,
    ProviderRefund,
)
from app.core.logging import get_logger

log = get_logger()


class MercadoPagoClient:
    """Crea preferencias de Checkout Pro y consulta pagos con el access token del vendedor."""

    def __init__(
        self,
        client: httpx.AsyncClient,
        *,
        api_url: str,
        access_token: str,
        notification_url: str,
        return_url: str,
        app_return_url: str = "",
    ) -> None:
        self._client = client
        self._api_url = api_url.rstrip("/")
        self._access_token = access_token
        self._notification_url = notification_url
        self._return_url = return_url
        # Sin URL propia para la app, se vuelve a la web como antes.
        self._app_return_url = app_return_url or return_url

    async def create_checkout(
        self, purchase: PointPurchase, *, return_to: CheckoutReturn = "web"
    ) -> str:
        return_url = self._app_return_url if return_to == "app" else self._return_url
        body: dict[str, object] = {
            "items": [
                {
                    "id": purchase.package_id,
                    "title": f"{purchase.points} puntos de Discordia",
                    "quantity": 1,
                    "currency_id": purchase.currency,
                    "unit_price": float(Decimal(purchase.price_cents) / 100),
                }
            ],
            "external_reference": str(purchase.id),
            "back_urls": {
                "success": return_url,
                "failure": return_url,
                "pending": return_url,
            },
        }
        # Mercado Pago solo redirige solo a una URL https; con http (front local) el usuario vuelve
        # con el botón "Volver al sitio".
        if return_url.startswith("https://"):
            body["auto_return"] = "approved"
        # Mercado Pago tiene que poder llegar a esta URL: en local queda vacía y el resultado no
        # se notifica.
        if self._notification_url:
            body["notification_url"] = self._notification_url

        payload = await self._request(
            "POST",
            "/checkout/preferences",
            json=body,
            # Un reintento de la misma compra reutiliza la preferencia en lugar de crear otra.
            headers={"X-Idempotency-Key": str(purchase.id)},
        )
        checkout_url = payload.get("init_point")
        if not isinstance(checkout_url, str) or not checkout_url:
            raise PaymentProviderError("Mercado Pago no devolvió la URL del checkout")
        return checkout_url

    async def get_payment(self, payment_id: str) -> ProviderPayment:
        payload = await self._request("GET", f"/v1/payments/{payment_id}")
        try:
            amount_cents = int(Decimal(str(payload["transaction_amount"])) * 100)
            return ProviderPayment(
                id=str(payload["id"]),
                status=str(payload["status"]),
                external_reference=payload.get("external_reference"),
                amount_cents=amount_cents,
                currency=str(payload["currency_id"]),
            )
        except (KeyError, InvalidOperation) as error:
            raise PaymentProviderError("Mercado Pago devolvió un pago incompleto") from error

    async def refund_payment(self, payment_id: str, *, idempotency_key: str) -> ProviderRefund:
        # Sin `amount`, Mercado Pago devuelve el total del pago. La clave de idempotencia hace
        # que reintentar un reembolso que quizás ya se hizo devuelva ese mismo reembolso.
        payload = await self._request(
            "POST",
            f"/v1/payments/{payment_id}/refunds",
            json={},
            headers={"X-Idempotency-Key": idempotency_key},
        )
        try:
            return ProviderRefund(id=str(payload["id"]), status=str(payload["status"]))
        except KeyError as error:
            raise PaymentProviderError("Mercado Pago devolvió un reembolso incompleto") from error

    async def _request(
        self,
        method: str,
        path: str,
        *,
        json: dict[str, object] | None = None,
        headers: dict[str, str] | None = None,
    ) -> dict[str, object]:
        if not self._access_token:
            raise PaymentProviderError("Falta configurar MERCADOPAGO_ACCESS_TOKEN")
        try:
            response = await self._client.request(
                method,
                f"{self._api_url}{path}",
                json=json,
                headers={"Authorization": f"Bearer {self._access_token}", **(headers or {})},
            )
        except httpx.HTTPError as error:
            raise PaymentProviderError("No se pudo contactar a Mercado Pago") from error

        if response.status_code not in (200, 201):
            log.error("mercadopago_request_failed", path=path, status=response.status_code)
            # Un 4xx es una respuesta firme de que la operación no se hizo; un 5xx no asegura nada.
            error = (
                PaymentProviderRejectedError
                if 400 <= response.status_code < 500
                else PaymentProviderError
            )
            raise error(f"Mercado Pago respondió {response.status_code}")
        return response.json()
