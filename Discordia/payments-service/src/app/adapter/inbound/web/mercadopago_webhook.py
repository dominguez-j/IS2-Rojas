"""Webhook de notificaciones de pago de Mercado Pago.

Es el único endpoint sin access token: lo llama Mercado Pago, que se autentica con la firma
`x-signature`. Un 2xx confirma la recepción; cualquier otra respuesta hace que el proveedor
reintente más tarde.
"""

from typing import Annotated

from fastapi import APIRouter, Header, Query, Request, Response

from app.application.errors import PaymentsError
from app.core.logging import get_logger

from .dependencies import DependenciesProvider
from .points import payments_problem
from .problem_details import problem_response
from .schemas import INVALID_SIGNATURE_RESPONSE, PROBLEM_RESPONSES

log = get_logger()

_PAYMENT_TOPIC = "payment"


def mercadopago_webhook_router(get_dependencies: DependenciesProvider) -> APIRouter:
    router = APIRouter()

    @router.post(
        "/api/v1/points/webhooks/mercadopago",
        summary="Recibir una notificación de pago de Mercado Pago",
        description=(
            "Verifica la firma y consulta el pago a la API de Mercado Pago antes de aprobar o "
            "rechazar la compra; el cuerpo recibido no se usa como fuente del resultado. "
            "Notificaciones de otros tópicos se confirman sin procesar."
        ),
        tags=["webhooks"],
        status_code=200,
        responses={**INVALID_SIGNATURE_RESPONSE, 502: PROBLEM_RESPONSES[502]},
    )
    async def receive_notification(
        request: Request,
        data_id: Annotated[str | None, Query(alias="data.id", max_length=64)] = None,
        topic: Annotated[str | None, Query(alias="type", max_length=32)] = None,
        signature: Annotated[str, Header(alias="x-signature")] = "",
        request_id: Annotated[str, Header(alias="x-request-id")] = "",
    ) -> Response:
        dependencies = get_dependencies()
        if not data_id or not dependencies.webhook_signature_verifier.is_valid(
            signature=signature, request_id=request_id, data_id=data_id
        ):
            log.warning("mercadopago_invalid_signature", data_id=data_id)
            return problem_response(
                status=401,
                code="invalid_signature",
                detail="La firma de la notificación no es válida",
                instance=request.url.path,
            )
        if topic != _PAYMENT_TOPIC:
            return Response(status_code=200)

        try:
            outcome = await dependencies.process_payment_notification.execute(data_id)
        except PaymentsError as error:
            return payments_problem(request, error)
        log.info("mercadopago_payment_processed", payment_id=data_id, outcome=outcome)
        return Response(status_code=200)

    return router
