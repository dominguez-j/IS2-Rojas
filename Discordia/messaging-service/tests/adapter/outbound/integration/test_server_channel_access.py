from uuid import UUID, uuid4

import httpx
import pytest

from app.adapter.outbound.integration.server_channel_access import (
    ServerChannelAccessClient,
)
from app.application.errors import (
    ChannelAccessUnavailableError,
    ChannelNotFoundError,
    MentionDirectoryUnavailableError,
)
from app.application.model.read_state import VisibleChannel

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")


def _client(handler: httpx.MockTransport) -> httpx.AsyncClient:
    return httpx.AsyncClient(transport=handler)


def _adapter(client: httpx.AsyncClient) -> ServerChannelAccessClient:
    return ServerChannelAccessClient(
        client, base_url="http://servers-service", internal_secret="secret"
    )


@pytest.mark.asyncio
async def test_maps_a_successful_authorization() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == (f"/internal/servers/channels/{CHANNEL_ID}/authorization")
        assert request.url.params["username"] == "lucia"
        assert request.headers["authorization"] == "Internal secret"
        return httpx.Response(
            200,
            json={
                "channelId": str(CHANNEL_ID),
                "serverId": str(uuid4()),
                "type": "TEXT",
                "permissions": ["view_channels", "send_messages"],
                "blockedWords": ["insulto", "spam"],
            },
        )

    async with _client(httpx.MockTransport(handler)) as client:
        access = await _adapter(client).authorize(CHANNEL_ID, "lucia")

    assert access.channel_id == CHANNEL_ID
    assert access.type == "TEXT"
    assert access.grants("send_messages") is True
    assert access.grants("manage_messages") is False
    assert access.blocked_words == frozenset({"insulto", "spam"})


@pytest.mark.asyncio
async def test_treats_missing_blocked_words_as_empty() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(
            200,
            json={
                "channelId": str(CHANNEL_ID),
                "serverId": str(uuid4()),
                "type": "TEXT",
                "permissions": ["view_channels", "send_messages"],
            },
        )

    async with _client(httpx.MockTransport(handler)) as client:
        access = await _adapter(client).authorize(CHANNEL_ID, "lucia")

    assert access.blocked_words == frozenset()


@pytest.mark.asyncio
async def test_maps_a_missing_channel_to_channel_not_found() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(404, json={"title": "not found"})

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelNotFoundError):
            await _adapter(client).authorize(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_a_rejected_credential_to_unavailable() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(401)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelAccessUnavailableError):
            await _adapter(client).authorize(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_an_unexpected_status_to_unavailable() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(500)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelAccessUnavailableError):
            await _adapter(client).authorize(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_a_connection_error_to_unavailable() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("boom", request=request)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelAccessUnavailableError):
            await _adapter(client).authorize(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_the_visible_channels_of_a_user() -> None:
    server_id = uuid4()

    async def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == "/internal/servers/users/lucia/channels"
        assert request.headers["authorization"] == "Internal secret"
        return httpx.Response(
            200, json=[{"channelId": str(CHANNEL_ID), "serverId": str(server_id)}]
        )

    async with _client(httpx.MockTransport(handler)) as client:
        channels = await _adapter(client).list_visible_channels("lucia")

    assert channels == [VisibleChannel(channel_id=CHANNEL_ID, server_id=server_id)]


@pytest.mark.parametrize("status", [401, 422, 500])
@pytest.mark.asyncio
async def test_maps_a_failed_visible_channels_listing_to_unavailable(status: int) -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(status, json={"title": "error"})

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelAccessUnavailableError):
            await _adapter(client).list_visible_channels("lucia")


@pytest.mark.asyncio
async def test_maps_a_network_failure_listing_visible_channels_to_unavailable() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("sin red", request=request)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(ChannelAccessUnavailableError):
            await _adapter(client).list_visible_channels("lucia")


@pytest.mark.asyncio
async def test_maps_the_mention_directory_of_a_channel() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        assert request.url.path == (f"/internal/servers/channels/{CHANNEL_ID}/mention-targets")
        assert request.url.params["username"] == "lucia"
        assert request.headers["authorization"] == "Internal secret"
        return httpx.Response(
            200,
            json={
                "channelId": str(CHANNEL_ID),
                "serverId": str(uuid4()),
                "canMentionEveryone": True,
                "roles": ["Moderador", "Staff Senior"],
                "members": [
                    {"username": "Mateo", "roles": ["Moderador"]},
                    {"username": "nico", "roles": ["Moderador", "Staff Senior"]},
                ],
            },
        )

    async with _client(httpx.MockTransport(handler)) as client:
        directory = await _adapter(client).mention_targets(CHANNEL_ID, "lucia")

    assert directory.can_mention_everyone is True
    assert directory.roles == ("Moderador", "Staff Senior")
    assert directory.members == {
        "mateo": ("Moderador",),
        "nico": ("Moderador", "Staff Senior"),
    }


@pytest.mark.asyncio
async def test_maps_a_rejected_mention_directory_to_unavailable() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(401)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(MentionDirectoryUnavailableError):
            await _adapter(client).mention_targets(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_an_unexpected_mention_directory_status_to_unavailable() -> None:
    async def handler(_request: httpx.Request) -> httpx.Response:
        return httpx.Response(500)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(MentionDirectoryUnavailableError):
            await _adapter(client).mention_targets(CHANNEL_ID, "lucia")


@pytest.mark.asyncio
async def test_maps_a_mention_directory_connection_error_to_unavailable() -> None:
    async def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("boom", request=request)

    async with _client(httpx.MockTransport(handler)) as client:
        with pytest.raises(MentionDirectoryUnavailableError):
            await _adapter(client).mention_targets(CHANNEL_ID, "lucia")
