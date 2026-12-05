import json
from pathlib import Path
from typing import Any

from app.adapter.inbound.web.openapi import OPENAPI_TITLE, OPENAPI_VERSION
from app.main import app

VERSIONED_SPEC = Path(__file__).resolve().parents[4] / "docs" / "openapi" / "openapi.json"
MESSAGES_PATH = "/api/v1/channels/{channel_id}/messages"
PROBLEM_STATUSES = ("401", "403", "404", "422", "500")


def _operation() -> dict[str, Any]:
    return app.openapi()["paths"][MESSAGES_PATH]["get"]


def test_documents_the_public_contract_metadata() -> None:
    spec = app.openapi()

    assert spec["info"]["title"] == OPENAPI_TITLE
    assert spec["info"]["version"] == OPENAPI_VERSION
    assert spec["servers"] == [
        {"url": "/", "description": "Prefijo público expuesto por el API Gateway"}
    ]
    bearer = spec["components"]["securitySchemes"]["bearerAuth"]
    assert bearer["scheme"] == "bearer"
    assert bearer["bearerFormat"] == "JWT"


def test_documents_the_history_endpoint_and_its_errors() -> None:
    operation = _operation()

    assert operation["security"] == [{"bearerAuth": []}]
    assert operation["responses"]["200"]["content"]["application/json"]["schema"] == {
        "$ref": "#/components/schemas/HistoryPage"
    }
    for status in PROBLEM_STATUSES:
        assert "application/problem+json" in operation["responses"][status]["content"]
    assert "ProblemDetail" in app.openapi()["components"]["schemas"]


def test_internal_probes_are_not_part_of_the_public_spec() -> None:
    assert all(not path.startswith("/internal/") for path in app.openapi()["paths"])


def test_versioned_spec_is_in_sync_with_the_app() -> None:
    assert VERSIONED_SPEC.exists(), "Falta docs/openapi/openapi.json; ejecutar `make openapi`"

    versioned = json.loads(VERSIONED_SPEC.read_text(encoding="utf-8"))

    assert versioned == app.openapi(), (
        "El spec versionado quedó desactualizado; ejecutar `make openapi`"
    )
