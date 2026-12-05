import json

import httpx
import pytest

from app.adapter.outbound.payment.mercadopago import MercadoPagoClient
from app.application.errors import PaymentProviderError, PaymentProviderRejectedError
from tests.support import point_purchase

API_URL = "https://api.mercadopago.test"


def _client(
    handler,
    *,
    access_token: str = "TEST-token",
    notification_url: str = "",
    return_url: str = "https://app.test/points",
    app_return_url: str = "",
) -> MercadoPagoClient:
    return MercadoPagoClient(
        httpx.AsyncClient(transport=httpx.MockTransport(handler)),
        api_url=API_URL,
        access_token=access_token,
        notification_url=notification_url,
        return_url=return_url,
        app_return_url=app_return_url,
    )


async def test_creates_a_preference_with_the_purchase_as_external_reference() -> None:
    purchase = point_purchase(points=550)
    requests: list[httpx.Request] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        requests.append(request)
        return httpx.Response(201, json={"id": "pref-1", "init_point": "https://mp.test/pay"})

    checkout_url = await _client(
        handler, notification_url="https://gateway.test/webhook"
    ).create_checkout(purchase)

    assert checkout_url == "https://mp.test/pay"
    request = requests[0]
    assert request.url == f"{API_URL}/checkout/preferences"
    assert request.headers["Authorization"] == "Bearer TEST-token"
    assert request.headers["X-Idempotency-Key"] == str(purchase.id)
    body = json.loads(request.content)
    assert body["external_reference"] == str(purchase.id)
    assert body["notification_url"] == "https://gateway.test/webhook"
    assert body["items"] == [
        {
            "id": "points-100",
            "title": "550 puntos de Discordia",
            "quantity": 1,
            "currency_id": "ARS",
            "unit_price": 1000.0,
        }
    ]


async def test_omits_the_notification_url_when_not_configured() -> None:
    bodies: list[dict] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        bodies.append(json.loads(request.content))
        return httpx.Response(201, json={"init_point": "https://mp.test/pay"})

    await _client(handler).create_checkout(point_purchase())

    assert "notification_url" not in bodies[0]


async def test_returns_automatically_only_to_an_https_url() -> None:
    bodies: list[dict] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        bodies.append(json.loads(request.content))
        return httpx.Response(201, json={"init_point": "https://mp.test/pay"})

    await _client(handler).create_checkout(point_purchase())
    await _client(handler, return_url="http://localhost:8081/points").create_checkout(
        point_purchase()
    )

    assert bodies[0]["auto_return"] == "approved"
    assert bodies[0]["back_urls"]["success"] == "https://app.test/points"
    assert "auto_return" not in bodies[1]
    assert bodies[1]["back_urls"]["failure"] == "http://localhost:8081/points"


async def test_a_checkout_from_the_app_returns_to_the_app_page() -> None:
    bodies: list[dict] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        bodies.append(json.loads(request.content))
        return httpx.Response(201, json={"init_point": "https://mp.test/pay"})

    client = _client(handler, app_return_url="https://app.test/checkout-return")
    await client.create_checkout(point_purchase(), return_to="app")
    await client.create_checkout(point_purchase())

    assert bodies[0]["back_urls"] == {
        "success": "https://app.test/checkout-return",
        "failure": "https://app.test/checkout-return",
        "pending": "https://app.test/checkout-return",
    }
    assert bodies[0]["auto_return"] == "approved"
    assert bodies[1]["back_urls"]["success"] == "https://app.test/points"


async def test_without_an_app_page_the_app_returns_to_the_web() -> None:
    bodies: list[dict] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        bodies.append(json.loads(request.content))
        return httpx.Response(201, json={"init_point": "https://mp.test/pay"})

    await _client(handler).create_checkout(point_purchase(), return_to="app")

    assert bodies[0]["back_urls"]["success"] == "https://app.test/points"


async def test_reads_the_payment_from_the_api() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        assert request.url == f"{API_URL}/v1/payments/123"
        return httpx.Response(
            200,
            json={
                "id": 123,
                "status": "approved",
                "external_reference": "ref-1",
                "transaction_amount": 5000.5,
                "currency_id": "ARS",
            },
        )

    payment = await _client(handler).get_payment("123")

    assert payment.id == "123"
    assert payment.status == "approved"
    assert payment.external_reference == "ref-1"
    assert payment.amount_cents == 500050


async def test_an_error_response_is_a_provider_error() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(401, json={"message": "invalid token"})

    with pytest.raises(PaymentProviderError):
        await _client(handler).get_payment("123")


async def test_a_network_failure_is_a_provider_error() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("down", request=request)

    with pytest.raises(PaymentProviderError):
        await _client(handler).create_checkout(point_purchase())


async def test_an_incomplete_response_is_a_provider_error() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"id": 123})

    with pytest.raises(PaymentProviderError):
        await _client(handler).get_payment("123")


async def test_a_preference_without_checkout_url_is_a_provider_error() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(201, json={"id": "pref-1"})

    with pytest.raises(PaymentProviderError):
        await _client(handler).create_checkout(point_purchase())


async def test_without_access_token_nothing_is_sent() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        raise AssertionError("no debería llamar a la API")

    with pytest.raises(PaymentProviderError):
        await _client(handler, access_token="").create_checkout(point_purchase())


async def test_refunds_the_whole_payment_with_an_idempotency_key() -> None:
    requests: list[httpx.Request] = []

    async def handler(request: httpx.Request) -> httpx.Response:
        requests.append(request)
        return httpx.Response(201, json={"id": 987, "payment_id": 123, "status": "approved"})

    refund = await _client(handler).refund_payment("123", idempotency_key="refund-abc")

    assert (refund.id, refund.status) == ("987", "approved")
    request = requests[0]
    assert request.url == f"{API_URL}/v1/payments/123/refunds"
    assert request.headers["X-Idempotency-Key"] == "refund-abc"
    assert json.loads(request.content) == {}


async def test_a_refund_refused_by_the_api_is_a_rejection() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(400, json={"message": "Payment already refunded"})

    with pytest.raises(PaymentProviderRejectedError):
        await _client(handler).refund_payment("123", idempotency_key="refund-abc")


async def test_a_server_error_on_a_refund_is_not_a_rejection() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(503)

    with pytest.raises(PaymentProviderError) as raised:
        await _client(handler).refund_payment("123", idempotency_key="refund-abc")

    assert not isinstance(raised.value, PaymentProviderRejectedError)
