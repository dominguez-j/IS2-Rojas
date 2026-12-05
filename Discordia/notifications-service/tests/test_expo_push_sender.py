import json
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import httpx
import pytest

from app.adapter.outbound.integration.expo_push_sender import ExpoPushError, ExpoPushSender
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.application.model.chat_push import ChannelMessagePush, DirectMessagePush, PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import UnregisteredPushToken
from app.application.port.outbound.expo_receipts import ExpoReceiptLookupError

TOKEN = "ExpoPushToken[synthetic]"


async def test_call_uses_its_own_group_and_absolute_expiration():
    expires_at = datetime.now(UTC) + timedelta(seconds=29)
    call = IncomingCallPush(uuid4(), "alice", "reader", True, expires_at)

    def handle(request):
        payload = json.loads(request.content)
        assert payload["expiration"] == int(expires_at.timestamp())
        assert payload["categoryId"] == "incoming_call"
        assert payload["collapseId"] == f"call:{call.call_id}"
        assert payload["data"] == {
            "version": 2,
            "scope": "call",
            "callId": str(call.call_id),
            "recipientUsername": "reader",
            "environment": "test",
            "video": True,
            "notificationGroup": f"call:{call.call_id}",
            "expiresAt": expires_at.isoformat(),
        }
        return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket"}})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        sender = ExpoPushSender(client)
        assert await sender.send(TOKEN, call, recipient=PushRecipient("reader", "test")) == "ticket"
        expired = IncomingCallPush(uuid4(), "alice", "reader", False, datetime.now(UTC))
        assert await sender.send(TOKEN, expired) is None


@pytest.mark.parametrize("channel", [False, True])
async def test_sends_message_preview_and_versioned_navigation_data(channel):
    message_id, target = uuid4(), uuid4()
    if channel:
        server = uuid4()
        event = ChannelMessagePush(message_id, server, target, "ana", "private preview")
        scope = {"scope": "channel", "serverId": str(server), "channelId": str(target)}
    else:
        event = DirectMessagePush(message_id, target, "ana", "bruno", "private preview")
        scope = {"scope": "dm", "conversationId": str(target)}

    def handle(request):
        assert request.method == "POST"
        assert str(request.url) == "https://exp.host/--/api/v2/push/send"
        assert request.headers["Authorization"] == "Bearer synthetic-access"
        payload = json.loads(request.content)
        assert payload["to"] == TOKEN
        assert "categoryId" not in payload
        group = f"channel:{server}:{target}" if channel else f"dm:{target}"
        assert payload["collapseId"] == group
        assert payload["data"] == {
            "version": 1,
            "messageId": str(message_id),
            "notificationGroup": group,
            **scope,
        }
        assert payload["body"] == "private preview"
        return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket"}})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        transport = ExpoPushSender(client, access_token="synthetic-access")
        sender = RoutingPushSender({"expo": transport})
        assert await sender.send("expo", TOKEN, event) == "ticket"


async def test_uses_recipient_identity_in_android_background_title():
    event = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "ana", "private preview")

    def handle(request):
        payload = json.loads(request.content)
        assert payload["title"] == "bruno · Discordia"
        assert payload["body"] == "private preview"
        assert payload["collapseId"] == f"channel:{event.server_id}:{event.channel_id}"
        assert payload["data"] == {
            "version": 2,
            "messageId": str(event.message_id),
            "notificationGroup": f"channel:{event.server_id}:{event.channel_id}",
            "scope": "channel",
            "serverId": str(event.server_id),
            "channelId": str(event.channel_id),
            "recipientUsername": "bruno",
            "environment": "test",
        }
        return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket"}})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        await ExpoPushSender(client).send(TOKEN, event, recipient=PushRecipient("bruno", "test"))


@pytest.mark.parametrize(
    ("response", "reason"),
    [
        (httpx.Response(429), "rate_limited"),
        (httpx.Response(503), "upstream_failure"),
        (httpx.Response(401), "http_rejected"),
        (httpx.Response(200, content=b"invalid"), "invalid_response"),
        (httpx.Response(200, json={"data": {"status": "ok"}}), "invalid_response"),
    ],
)
async def test_failures_use_safe_codes_without_retries(response, reason):
    calls = []

    def handle(request):
        calls.append(request)
        return response

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private")
        with pytest.raises(ExpoPushError) as failure:
            await ExpoPushSender(client).send(TOKEN, event)
        assert failure.value.code == reason
        assert "private" not in str(failure.value)
    assert len(calls) == 1


async def test_device_not_registered_invalidates_the_installation():
    response = httpx.Response(
        200,
        json={
            "data": {
                "status": "error",
                "message": "private",
                "details": {"error": "DeviceNotRegistered"},
            }
        },
    )
    async with httpx.AsyncClient(transport=httpx.MockTransport(lambda _: response)) as client:
        event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private")
        with pytest.raises(UnregisteredPushToken):
            await ExpoPushSender(client).send(TOKEN, event)


async def test_timeout_is_classified():
    def handle(request):
        assert json.loads(request.content)["body"] == "preview"
        assert "Authorization" not in request.headers
        raise httpx.ReadTimeout("synthetic timeout")

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "preview")
        with pytest.raises(ExpoPushError, match="timeout"):
            await ExpoPushSender(client).send(TOKEN, event)


async def test_receipt_lookup_posts_ticket_ids_and_classifies_only_requested_receipts():
    ids = ["accepted", "unregistered", "failed", "missing", "malformed"]

    def handle(request):
        assert request.method == "POST"
        assert str(request.url) == "https://exp.host/--/api/v2/push/getReceipts"
        assert request.headers["Authorization"] == "Bearer synthetic-access"
        assert json.loads(request.content) == {"ids": ids}
        return httpx.Response(
            200,
            json={
                "data": {
                    "accepted": {"status": "ok"},
                    "unregistered": {
                        "status": "error",
                        "message": "private",
                        "details": {"error": "DeviceNotRegistered"},
                    },
                    "failed": {"status": "error", "details": {"error": "InvalidCredentials"}},
                    "malformed": {"status": "unknown"},
                    "unsolicited": {"status": "ok"},
                }
            },
        )

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        sender = ExpoPushSender(client, access_token="synthetic-access")
        assert await sender.get_receipts(ids) == {
            "accepted": "accepted",
            "unregistered": "device_not_registered",
            "failed": "failed",
        }


@pytest.mark.parametrize(
    ("response", "reason", "retryable"),
    [
        (httpx.Response(429), "rate_limited", True),
        (httpx.Response(502), "upstream_failure", True),
        (httpx.Response(403), "http_rejected", False),
        (httpx.Response(200, json={"data": []}), "invalid_response", True),
        (httpx.Response(200, json={"errors": [{"message": "private"}]}), "invalid_response", True),
    ],
)
async def test_receipts_surface_safe_request_failure_codes(response, reason, retryable):
    async with httpx.AsyncClient(transport=httpx.MockTransport(lambda _: response)) as client:
        with pytest.raises(ExpoReceiptLookupError, match=f"^{reason}$") as error:
            await ExpoPushSender(client).get_receipts(["ticket"])
        assert error.value.retryable is retryable


async def test_empty_or_oversized_receipt_batch_does_not_contact_expo():
    def handle(_):
        pytest.fail("unexpected request")

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        sender = ExpoPushSender(client)
        assert await sender.get_receipts([]) == {}
        with pytest.raises(ValueError, match="provider limit"):
            await sender.get_receipts([f"ticket-{i}" for i in range(1001)])
