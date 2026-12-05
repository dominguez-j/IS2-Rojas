from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.outbound.integration.routing_push_sender import (
    RoutingPushSender,
    UnsupportedPushProvider,
)
from app.application.model.chat_push import DirectMessagePush


async def test_routes_each_provider_to_its_transport() -> None:
    expo = AsyncMock()
    web = AsyncMock()
    sender = RoutingPushSender({"expo": expo, "webpush": web})
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private")

    await sender.send("webpush", "subscription", event)

    web.send.assert_awaited_once_with("subscription", event)
    expo.send.assert_not_awaited()


async def test_rejects_an_unconfigured_provider() -> None:
    sender = RoutingPushSender({})
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private")

    with pytest.raises(UnsupportedPushProvider):
        await sender.send("webpush", "subscription", event)
