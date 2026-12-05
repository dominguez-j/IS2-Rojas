import json
from pathlib import Path

from app.adapter.inbound.web.openapi import OPENAPI_TITLE, OPENAPI_VERSION
from app.main import app

VERSIONED_SPEC = Path(__file__).resolve().parents[4] / "docs" / "openapi" / "openapi.json"


def test_documents_the_public_contract_metadata() -> None:
    spec = app.openapi()

    assert spec["info"]["title"] == OPENAPI_TITLE
    assert spec["info"]["version"] == OPENAPI_VERSION
    assert spec["servers"] == [
        {"url": "/", "description": "Prefijo público expuesto por el API Gateway"}
    ]
    assert "ProblemDetail" in spec["components"]["schemas"]
    assert spec["components"]["securitySchemes"]["bearerAuth"]["scheme"] == "bearer"


def test_documents_the_points_endpoints_as_authenticated() -> None:
    paths = app.openapi()["paths"]

    for path in ("/api/v1/points/packages", "/api/v1/points/balance", "/api/v1/points/history"):
        assert paths[path]["get"]["security"] == [{"bearerAuth": []}]
    assert paths["/api/v1/points/purchases"]["post"]["security"] == [{"bearerAuth": []}]
    assert paths["/api/v1/points/purchases/{purchase_id}"]["get"]["security"] == [
        {"bearerAuth": []}
    ]
    assert paths["/api/v1/points/purchases/{purchase_id}/refund"]["post"]["security"] == [
        {"bearerAuth": []}
    ]


def test_the_mercadopago_webhook_is_the_only_endpoint_without_token() -> None:
    webhook = app.openapi()["paths"]["/api/v1/points/webhooks/mercadopago"]["post"]

    assert "security" not in webhook


def test_internal_probes_are_not_part_of_the_public_spec() -> None:
    assert all(not path.startswith("/internal/") for path in app.openapi().get("paths", {}))


def test_versioned_spec_is_in_sync_with_the_app() -> None:
    assert VERSIONED_SPEC.exists(), "Falta docs/openapi/openapi.json; ejecutar `make openapi`"

    versioned = json.loads(VERSIONED_SPEC.read_text(encoding="utf-8"))

    assert versioned == app.openapi(), (
        "El spec versionado quedó desactualizado; ejecutar `make openapi`"
    )
