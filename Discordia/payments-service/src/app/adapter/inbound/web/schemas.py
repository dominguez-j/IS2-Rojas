"""Esquemas Pydantic del contrato HTTP y respuestas Problem Details (RFC 9457)."""

from datetime import datetime
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

PROBLEM_CONTENT_TYPE = "application/problem+json"


class ProblemDetail(BaseModel):
    """Cuerpo de error RFC 9457 devuelto por los endpoints REST."""

    type: str
    title: str
    status: int
    detail: str
    instance: str


class PointPackagePayload(BaseModel):
    """Paquete a la venta; el cliente compra por `id` y nunca envía el monto."""

    model_config = ConfigDict(populate_by_name=True)

    id: str
    points: int
    price_cents: int = Field(alias="priceCents", description="Precio en centavos de `currency`")
    currency: str = Field(description="Código ISO 4217, por ejemplo `ARS`")


class PointPackageList(BaseModel):
    items: list[PointPackagePayload]


class PointsBalance(BaseModel):
    balance: int = Field(description="Puntos disponibles: suma de todos los movimientos")


class LedgerEntryPayload(BaseModel):
    """Movimiento del saldo: positivo acredita y negativo debita."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    points: int
    reason: str = Field(
        description=(
            "Origen del movimiento: `purchase`, `refund` (se descontaron los puntos de un "
            "reembolso) o `refund_reverted` (se devolvieron porque el reembolso se rechazó)"
        )
    )
    package_id: str | None = Field(alias="packageId")
    created_at: datetime = Field(alias="createdAt")
    purchase_id: UUID | None = Field(alias="purchaseId", description="Compra del movimiento")
    refundable_until: datetime | None = Field(
        alias="refundableUntil",
        description=(
            "Solo en la acreditación de una compra aprobada: hasta cuándo se puede pedir el "
            "reembolso. El cliente compara con la hora actual"
        ),
    )


class PointsHistory(BaseModel):
    """Movimientos del usuario, los más recientes primero."""

    items: list[LedgerEntryPayload]


class PurchaseRequest(BaseModel):
    """Pedido de compra: solo el paquete; el precio sale del catálogo."""

    model_config = ConfigDict(populate_by_name=True)

    package_id: str = Field(alias="packageId", min_length=1, max_length=32)
    return_to: Literal["web", "app"] = Field(
        default="web",
        alias="returnTo",
        description=(
            "Adónde vuelve el usuario al terminar el checkout: `web` (por defecto) o `app`, "
            "que pasa por una página que reabre la app mobile."
        ),
    )


class PurchasePayload(BaseModel):
    """Compra del usuario y su estado según los pagos notificados por el proveedor."""

    model_config = ConfigDict(populate_by_name=True)

    id: UUID
    package_id: str = Field(alias="packageId")
    points: int
    price_cents: int = Field(alias="priceCents")
    currency: str
    status: str = Field(
        description=(
            "`pending`, `approved` (puntos acreditados), `rejected`, `refund_pending` (puntos "
            "descontados, falta que el proveedor confirme la devolución) o `refunded`"
        )
    )
    checkout_url: str | None = Field(
        alias="checkoutUrl", description="Checkout del proveedor al que se redirige al usuario"
    )
    created_at: datetime = Field(alias="createdAt")


def _problem(description: str) -> dict[str, object]:
    return {
        "description": description,
        "content": {
            PROBLEM_CONTENT_TYPE: {
                "schema": {"$ref": "#/components/schemas/ProblemDetail"},
            }
        },
    }


INVALID_SIGNATURE_RESPONSE: dict[int, dict[str, object]] = {
    401: _problem("La firma de la notificación no es válida"),
}

MALFORMED_BODY_RESPONSE: dict[int, dict[str, object]] = {
    400: _problem("El cuerpo de la solicitud no es JSON válido"),
}

PROBLEM_RESPONSES: dict[int, dict[str, object]] = {
    401: _problem("Falta el access token o no es válido"),
    404: _problem("El recurso no existe"),
    409: _problem("La operación no es válida para el estado actual del recurso"),
    422: _problem("Parámetros de la solicitud inválidos"),
    500: _problem("Error interno del servicio"),
    502: _problem("El proveedor de pagos no está disponible"),
}
