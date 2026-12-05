import json
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from aiohttp import ClientSession, web
from py_vapid import Vapid
from pywebpush import WebPushException

from app.adapter.outbound.integration import web_push_sender
from app.adapter.outbound.integration.web_push_sender import WebPushError, WebPushSender
from app.application.model.chat_push import ChannelMessagePush, DirectMessagePush, PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import UnregisteredPushToken

SUBSCRIPTION = json.dumps(
    {
        "endpoint": "https://fcm.googleapis.com/wp/subscriptions/123",
        "keys": {"p256dh": "browser-public-key", "auth": "browser-auth-secret"},
    }
)
WNS_ENDPOINT = "https://wns2-test1.notify.windows.com/w/?token=synthetic%2Fsubscription"
WNS_SUBSCRIPTION = json.dumps(json.loads(SUBSCRIPTION) | {"endpoint": WNS_ENDPOINT})


@pytest.fixture
def sender(vapid_raw_key: str) -> WebPushSender:
    return WebPushSender(vapid_raw_key, "mailto:ops@example.com")


def test_invalid_vapid_key_reports_configuration_error() -> None:
    with pytest.raises(ValueError, match="WEB_PUSH_VAPID_PRIVATE_KEY") as error:
        WebPushSender("invalid-test-key", "mailto:ops@example.com")
    assert "invalid-test-key" not in str(error.value)


async def test_sends_encrypted_web_push_with_navigation_data(monkeypatch, sender) -> None:
    send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", send)
    conversation_id = uuid4()
    event = DirectMessagePush(uuid4(), conversation_id, "ana", "bruno", "private preview")

    await sender.send(SUBSCRIPTION, event)

    payload = json.loads(send.await_args.kwargs["data"])
    assert payload == {
        "title": "Discordia",
        "body": "private preview",
        "data": {
            "version": 1,
            "messageId": str(event.message_id),
            "notificationGroup": f"dm:{conversation_id}",
            "scope": "dm",
            "conversationId": str(conversation_id),
        },
    }
    assert isinstance(send.await_args.kwargs["vapid_private_key"], Vapid)
    assert send.await_args.kwargs["vapid_claims"] == {"sub": "mailto:ops@example.com"}
    assert not send.await_args.kwargs.get("headers")


async def test_wns_uses_raw_headers_with_vapid_and_a_positive_ttl(monkeypatch, sender) -> None:
    send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", send)
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "preview")

    await sender.send(WNS_SUBSCRIPTION, event)

    assert send.await_args.args[0]["endpoint"] == WNS_ENDPOINT
    assert send.await_args.kwargs["headers"] == {
        "X-WNS-Type": "wns/raw",
        "Content-Type": "application/octet-stream",
    }
    assert send.await_args.kwargs["ttl"] == 300
    assert send.await_args.kwargs["vapid_claims"] == {"sub": "mailto:ops@example.com"}


async def test_call_applies_its_deadline_to_web_push_and_wns(monkeypatch, sender) -> None:
    send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", send)
    call = IncomingCallPush(
        uuid4(), "alice", "reader", False, datetime.now(UTC) + timedelta(seconds=30)
    )
    await sender.send(WNS_SUBSCRIPTION, call, recipient=PushRecipient("reader", "test"))
    kwargs = send.await_args.kwargs
    assert 0 < kwargs["ttl"] <= 30
    assert kwargs["headers"]["X-WNS-TTL"] == str(kwargs["ttl"])
    data = json.loads(kwargs["data"])["data"]
    assert (data["scope"], data["callId"], data["recipientUsername"]) == (
        "call",
        str(call.call_id),
        "reader",
    )
    expired = IncomingCallPush(uuid4(), "alice", "reader", False, datetime.now(UTC))
    await sender.send(WNS_SUBSCRIPTION, expired)
    send.assert_awaited_once()


async def test_rejects_a_stored_endpoint_outside_the_provider_policy(monkeypatch, sender) -> None:
    send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", send)
    token = json.dumps(json.loads(SUBSCRIPTION) | {"endpoint": "https://example.test/push"})
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "preview")

    with pytest.raises(UnregisteredPushToken):
        await sender.send(token, event)
    send.assert_not_awaited()


async def test_http_transport_does_not_follow_push_redirects(
    monkeypatch, unused_tcp_port, sender
) -> None:
    requests = []

    async def redirect(request):
        requests.append(request.path)
        raise web.HTTPTemporaryRedirect(location="/redirected")

    async def redirected(request):
        requests.append(request.path)
        return web.Response(status=201)

    application = web.Application()
    application.router.add_post("/push", redirect)
    application.router.add_post("/redirected", redirected)
    runner = web.AppRunner(application)
    await runner.setup()
    try:
        site = web.TCPSite(runner, "127.0.0.1", unused_tcp_port)
        await site.start()

        async def send(_, *, aiohttp_session=None, **_kwargs):
            url = f"http://127.0.0.1:{unused_tcp_port}/push"
            if aiohttp_session is None:
                async with ClientSession() as session, session.post(url):
                    return
            async with aiohttp_session.post(url):
                return

        monkeypatch.setattr(web_push_sender, "webpush_async", send)
        event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "preview")

        with pytest.raises(WebPushError, match="transport_failure"):
            await sender.send(WNS_SUBSCRIPTION, event)
    finally:
        await runner.cleanup()
    assert requests == ["/push"]


async def test_includes_public_recipient_alias_for_the_web_worker(monkeypatch, sender) -> None:
    send = AsyncMock()
    monkeypatch.setattr(web_push_sender, "webpush_async", send)
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private preview")
    await sender.send(SUBSCRIPTION, event, recipient=PushRecipient("bruno", "test", "Bruno"))
    payload = json.loads(send.await_args.kwargs["data"])
    assert payload["title"] == "Discordia"
    assert payload["body"] == "private preview"
    assert payload["data"]["version"] == 2
    assert payload["data"]["recipientUsername"] == "bruno"
    assert payload["data"]["recipientAlias"] == "Bruno"
    assert payload["data"]["environment"] == "test"


@pytest.mark.parametrize("status", [404, 410])
async def test_expired_subscription_is_invalidated(monkeypatch, status, sender) -> None:
    failure = WebPushException("gone", response=SimpleNamespace(status=status))
    monkeypatch.setattr(web_push_sender, "webpush_async", AsyncMock(side_effect=failure))
    event = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "ana", "private")

    with pytest.raises(UnregisteredPushToken):
        await sender.send(WNS_SUBSCRIPTION, event)


async def test_transient_provider_failure_is_safe(monkeypatch, sender) -> None:
    failure = WebPushException("private response", response=SimpleNamespace(status=503))
    monkeypatch.setattr(web_push_sender, "webpush_async", AsyncMock(side_effect=failure))
    event = DirectMessagePush(uuid4(), uuid4(), "ana", "bruno", "private")

    with pytest.raises(WebPushError, match="provider_rejected"):
        await sender.send(SUBSCRIPTION, event)
