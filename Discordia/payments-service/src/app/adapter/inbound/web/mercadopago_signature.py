"""Verificación de la firma `x-signature` de las notificaciones de Mercado Pago."""

import hashlib
import hmac


class MercadoPagoSignatureVerifier:
    """Comprueba que la notificación la firmó Mercado Pago con la clave secreta del webhook.

    La firma es un HMAC-SHA256 del manifiesto `id:<data.id>;request-id:<x-request-id>;ts:<ts>;`.
    Aunque una notificación se reenvíe, solo dispara una consulta del pago a la API y la
    acreditación es idempotente, así que repetirla no acredita de nuevo.
    """

    def __init__(self, secret: str) -> None:
        self._secret = secret.encode("utf-8")

    def is_valid(self, *, signature: str, request_id: str, data_id: str) -> bool:
        if not self._secret:
            return False
        parts = dict(part.strip().split("=", 1) for part in signature.split(",") if "=" in part)
        timestamp = parts.get("ts")
        received = parts.get("v1")
        if not timestamp or not received:
            return False
        # El id del pago es numérico; los ids alfanuméricos se firman en minúsculas.
        manifest = f"id:{data_id.lower()};request-id:{request_id};ts:{timestamp};"
        expected = hmac.new(self._secret, manifest.encode("utf-8"), hashlib.sha256).hexdigest()
        return hmac.compare_digest(expected, received)
