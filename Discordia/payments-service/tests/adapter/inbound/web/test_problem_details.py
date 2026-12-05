from fastapi import FastAPI
from fastapi.testclient import TestClient
from pydantic import BaseModel

from app.adapter.inbound.web.problem_details import register_problem_details


class _Payload(BaseModel):
    amount: int


def _client() -> TestClient:
    app = FastAPI()
    register_problem_details(app)

    @app.post("/echo")
    async def echo(payload: _Payload) -> dict[str, int]:
        return {"amount": payload.amount}

    return TestClient(app)


def test_invalid_payload_is_reported_as_problem_details() -> None:
    response = _client().post("/echo", json={"amount": "no-es-un-numero"})

    assert response.status_code == 422
    assert response.headers["content-type"] == "application/problem+json"
    assert response.json() == {
        "type": "https://discordia.local/problems/invalid_payload",
        "title": "Solicitud inválida",
        "status": 422,
        "detail": "Los parámetros de la solicitud no son válidos",
        "instance": "/echo",
    }


def test_malformed_json_is_reported_as_problem_details() -> None:
    response = _client().post(
        "/echo", content="{no es json", headers={"content-type": "application/json"}
    )

    assert response.status_code in {400, 422}
    assert response.headers["content-type"] == "application/problem+json"


def test_other_http_errors_keep_the_default_handler() -> None:
    response = _client().get("/no-existe")

    assert response.status_code == 404
    assert response.json() == {"detail": "Not Found"}
