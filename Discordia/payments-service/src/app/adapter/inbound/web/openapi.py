"""Configuración del documento OpenAPI 3.1 de la API REST (ADR-005)."""

from typing import Any

from fastapi import FastAPI
from fastapi.openapi.utils import get_openapi

from .schemas import ProblemDetail

OPENAPI_TITLE = "Discordia Payments Service API"
OPENAPI_VERSION = "v1"
OPENAPI_DESCRIPTION = (
    "API REST del servicio de pagos de Discordia: catálogo de paquetes de puntos, compras con "
    "un proveedor de pagos externo, saldo e historial."
)

_SERVERS = [
    {"url": "/", "description": "Prefijo público expuesto por el API Gateway"},
]

_BEARER_AUTH = {
    "type": "http",
    "scheme": "bearer",
    "bearerFormat": "JWT",
}


def configure_openapi(app: FastAPI) -> None:
    """Publica metadata, servidores, seguridad y el esquema de errores en `app.openapi`."""

    def custom_openapi() -> dict[str, Any]:
        if app.openapi_schema:
            return app.openapi_schema
        schema = get_openapi(
            title=app.title,
            version=app.version,
            description=app.description,
            routes=app.routes,
            servers=_SERVERS,
        )
        components = schema.setdefault("components", {})
        components.setdefault("securitySchemes", {})["bearerAuth"] = _BEARER_AUTH
        components.setdefault("schemas", {})["ProblemDetail"] = ProblemDetail.model_json_schema()
        app.openapi_schema = schema
        return schema

    app.openapi = custom_openapi
