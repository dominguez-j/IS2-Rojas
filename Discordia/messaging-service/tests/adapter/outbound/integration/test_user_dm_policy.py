import httpx
import pytest

from app.adapter.outbound.integration.user_dm_policy import UserServiceDmPolicyClient
from app.application.errors import DmPolicyUnavailableError


def _adapter(client: httpx.AsyncClient) -> UserServiceDmPolicyClient:
    return UserServiceDmPolicyClient(
        client,
        base_url="http://users-service",
        internal_secret="secret",
    )


@pytest.mark.asyncio
async def test_maps_an_allowed_contact() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == "/internal/users/dm-policy"
        assert request.url.params["sender"] == "lucia"
        assert request.url.params["recipient"] == "mateo"
        assert request.headers["authorization"] == "Internal secret"
        return httpx.Response(200, json={"recipientExists": True, "blocked": False})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        result = await _adapter(client).check("lucia", "mateo")

    assert result.recipient_exists is True
    assert result.blocked is False


@pytest.mark.asyncio
async def test_maps_a_blocked_contact() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"recipientExists": True, "blocked": True})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        result = await _adapter(client).check("lucia", "mateo")

    assert result.blocked is True


@pytest.mark.asyncio
async def test_maps_a_missing_recipient() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"recipientExists": False, "blocked": False})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        result = await _adapter(client).check("lucia", "fantasma")

    assert result.recipient_exists is False


@pytest.mark.parametrize("status", [401, 422, 500])
@pytest.mark.asyncio
async def test_maps_unexpected_statuses_to_unavailable(status: int) -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status)

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        with pytest.raises(DmPolicyUnavailableError):
            await _adapter(client).check("lucia", "mateo")


@pytest.mark.asyncio
async def test_maps_an_invalid_payload_to_unavailable() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"recipientExists": "yes", "blocked": False})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        with pytest.raises(DmPolicyUnavailableError):
            await _adapter(client).check("lucia", "mateo")


@pytest.mark.asyncio
async def test_maps_a_network_failure_to_unavailable() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin red", request=request)

    async with httpx.AsyncClient(transport=httpx.MockTransport(handler)) as client:
        with pytest.raises(DmPolicyUnavailableError):
            await _adapter(client).check("lucia", "mateo")
