"""Errores HTTP en formato Problem Details (RFC 9457)."""

from fastapi import FastAPI, Request
from fastapi.exception_handlers import http_exception_handler
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, Response
from starlette.exceptions import HTTPException as StarletteHTTPException

from .schemas import PROBLEM_CONTENT_TYPE

_STATUS_BY_CODE: dict[str, int] = {
    "package_not_found": 404,
    "purchase_not_found": 404,
    "idempotency_key_conflict": 409,
    "refund_not_allowed": 409,
    "refund_window_expired": 409,
    "points_already_spent": 409,
    "invalid_payload": 422,
    "internal_error": 500,
    "payment_provider_unavailable": 502,
}

_TITLE_BY_CODE: dict[str, str] = {
    "unauthorized": "No autorizado",
    "invalid_signature": "Firma inválida",
    "package_not_found": "Paquete no encontrado",
    "purchase_not_found": "Compra no encontrada",
    "idempotency_key_conflict": "Clave de idempotencia en uso",
    "refund_not_allowed": "Reembolso no permitido",
    "refund_window_expired": "Plazo de reembolso vencido",
    "points_already_spent": "Puntos ya usados",
    "payment_provider_unavailable": "Proveedor de pagos no disponible",
    "invalid_payload": "Solicitud inválida",
    "malformed_body": "Cuerpo inválido",
    "internal_error": "Error interno",
}


def status_for_code(code: str) -> int:
    return _STATUS_BY_CODE.get(code, 500)


def problem_response(*, status: int, code: str, detail: str, instance: str) -> JSONResponse:
    return JSONResponse(
        status_code=status,
        media_type=PROBLEM_CONTENT_TYPE,
        content={
            "type": f"https://discordia.local/problems/{code}",
            "title": _TITLE_BY_CODE.get(code, "Error"),
            "status": status,
            "detail": detail,
            "instance": instance,
        },
    )


def register_problem_details(app: FastAPI) -> None:

    @app.exception_handler(StarletteHTTPException)
    async def _http_error(request: Request, error: StarletteHTTPException) -> Response:
        # FastAPI corta con 400 cuando el cuerpo no se puede leer como JSON, antes de validar.
        if error.status_code == 400:
            return problem_response(
                status=400,
                code="malformed_body",
                detail="El cuerpo de la solicitud no es JSON válido",
                instance=request.url.path,
            )
        return await http_exception_handler(request, error)

    @app.exception_handler(RequestValidationError)
    async def _validation_error(request: Request, _error: RequestValidationError) -> JSONResponse:
        return problem_response(
            status=422,
            code="invalid_payload",
            detail="Los parámetros de la solicitud no son válidos",
            instance=request.url.path,
        )
