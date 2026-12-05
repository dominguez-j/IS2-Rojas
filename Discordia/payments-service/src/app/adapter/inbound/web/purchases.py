"""Compras de paquetes de puntos del usuario autenticado."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Header, Request
from fastapi.responses import JSONResponse

from app.application.errors import PaymentsError
from app.application.model.purchase import PointPurchase
from app.application.port.inbound.points import CreatePurchaseCommand

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .points import payments_problem, unauthorized
from .schemas import MALFORMED_BODY_RESPONSE, PROBLEM_RESPONSES, PurchasePayload, PurchaseRequest

_AUTHENTICATED = {"security": [{"bearerAuth": []}]}
_IDEMPOTENCY_KEY_PATTERN = r"^[A-Za-z0-9_-]{8,64}$"


def purchases_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST de compras."""

    router = APIRouter()

    @router.post(
        "/api/v1/points/purchases",
        summary="Comprar un paquete de puntos",
        description=(
            "Crea la compra con el precio del catálogo y devuelve `checkoutUrl`, el checkout de "
            "Mercado Pago. Los puntos se acreditan cuando el proveedor confirma el pago, nunca "
            "por la vuelta del usuario a la app. Repetir el pedido con el mismo "
            "`Idempotency-Key` devuelve la misma compra (200) en lugar de crear otra (201)."
        ),
        tags=["purchases"],
        status_code=201,
        response_model=PurchasePayload,
        responses={
            200: {"model": PurchasePayload, "description": "Compra ya creada con esa clave"},
            **MALFORMED_BODY_RESPONSE,
            **{code: PROBLEM_RESPONSES[code] for code in (401, 404, 409, 422, 500, 502)},
        },
        openapi_extra=_AUTHENTICATED,
    )
    async def create_purchase(
        body: PurchaseRequest,
        request: Request,
        idempotency_key: Annotated[
            str, Header(alias="Idempotency-Key", pattern=_IDEMPOTENCY_KEY_PATTERN)
        ],
    ) -> JSONResponse:
        dependencies = get_dependencies()
        username = authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return unauthorized(request)
        try:
            result = await dependencies.create_purchase.execute(
                CreatePurchaseCommand(
                    username=username,
                    package_id=body.package_id,
                    idempotency_key=idempotency_key,
                    return_to=body.return_to,
                )
            )
        except PaymentsError as error:
            return payments_problem(request, error)
        return JSONResponse(
            status_code=201 if result.created else 200, content=_payload(result.purchase)
        )

    @router.get(
        "/api/v1/points/purchases/{purchase_id}",
        summary="Consultar el estado de una compra",
        description=(
            "El cliente la consulta al volver del checkout: `approved` significa que los puntos "
            "ya se acreditaron y `rejected` que el pago fue rechazado."
        ),
        tags=["purchases"],
        response_model=PurchasePayload,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 404, 422, 500)},
        openapi_extra=_AUTHENTICATED,
    )
    async def get_purchase(purchase_id: UUID, request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        username = authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return unauthorized(request)
        try:
            purchase = await dependencies.get_purchase.execute(purchase_id, username)
        except PaymentsError as error:
            return payments_problem(request, error)
        return JSONResponse(status_code=200, content=_payload(purchase))

    @router.post(
        "/api/v1/points/purchases/{purchase_id}/refund",
        summary="Pedir el reembolso de una compra",
        description=(
            "Devuelve el total de una compra aprobada hace 7 días o menos, siempre que el "
            "usuario todavía tenga sus puntos. Los puntos se descuentan antes de pedir la "
            "devolución a Mercado Pago. La respuesta trae el estado resultante: `refunded`, "
            "`refund_pending` (el cliente consulta la compra hasta que se resuelva) o "
            "`approved` si Mercado Pago rechazó el reembolso y se devolvieron los puntos. "
            "Repetir el pedido no reembolsa dos veces."
        ),
        tags=["purchases"],
        response_model=PurchasePayload,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 404, 409, 422, 500)},
        openapi_extra=_AUTHENTICATED,
    )
    async def request_refund(purchase_id: UUID, request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        username = authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return unauthorized(request)
        try:
            purchase = await dependencies.request_refund.execute(purchase_id, username)
        except PaymentsError as error:
            return payments_problem(request, error)
        return JSONResponse(status_code=200, content=_payload(purchase))

    return router


def _payload(purchase: PointPurchase) -> dict[str, object]:
    return PurchasePayload(
        id=purchase.id,
        package_id=purchase.package_id,
        points=purchase.points,
        price_cents=purchase.price_cents,
        currency=purchase.currency,
        status=purchase.status,
        checkout_url=purchase.checkout_url,
        created_at=purchase.created_at,
    ).model_dump(mode="json", by_alias=True)
