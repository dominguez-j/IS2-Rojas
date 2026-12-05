import json
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.inbound.messaging.chat_push import ChatPushConsumer, dm_push_key
from app.application.port.outbound.chat_push import PushDestination, UnregisteredPushToken
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.service.chat_push import SendChatPush, mute_duration

NOW = datetime(2026, 11, 12, tzinfo=UTC)
RECIPIENT = "ana.lopez"


def event(**changes):
    return json.dumps(
        {
            "eventId": str(uuid4()),
            "messageId": str(uuid4()),
            "occurredAt": NOW.isoformat(),
            "authorUsername": "bruno",
            "scope": "dm",
            "contentSlice": "🙂" * 40,
            "conversationId": str(uuid4()),
            "recipientUsername": RECIPIENT,
        }
        | changes
    ).encode()


@pytest.mark.parametrize(
    ("raw", "duration"),
    [
        ("", None),
        ("0d0h1m", timedelta(minutes=1)),
        ("7d0h0m", timedelta(days=7)),
    ],
)
def test_mute_duration(raw, duration):
    assert mute_duration(raw) == duration


@pytest.mark.parametrize("raw", ["0d0h0m", "7d0h1m", "8d0h0m", "0d24h0m", "0d0h60m", "1d", " "])
def test_invalid_mute_duration(raw):
    with pytest.raises(ValueError):
        mute_duration(raw)


async def test_consumer_sends_to_each_eligible_destination():
    store = AsyncMock()
    store.dm_tokens.return_value = [
        PushDestination(uuid4(), uuid4(), "expo", token) for token in ("fixture-a", "fixture-b")
    ]
    sender = AsyncMock()
    service = SendChatPush(store, sender, "test", clock=lambda: NOW)
    message = AsyncMock()
    consumer = ChatPushConsumer(lambda: service)

    await consumer.process(event(), dm_push_key(RECIPIENT), message)

    assert dm_push_key(RECIPIENT) == "message.notification.dm.YW5hLmxvcGV6.v1"
    assert dm_push_key(RECIPIENT) != dm_push_key("ana_lopez")
    store.dm_tokens.assert_awaited_once_with("test", RECIPIENT, "bruno", NOW)
    assert [(call.args[0], call.args[1]) for call in sender.send.await_args_list] == [
        ("expo", "fixture-a"),
        ("expo", "fixture-b"),
    ]
    assert sender.send.await_args.args[2].content_slice == "🙂" * 40
    message.ack.assert_awaited_once()


async def test_receipt_storage_failure_does_not_repeat_an_accepted_push():
    store = AsyncMock()
    store.dm_tokens.return_value = [
        PushDestination(uuid4(), uuid4(), "expo", "expo-fixture"),
        PushDestination(uuid4(), uuid4(), "webpush", "web-fixture"),
    ]
    sender = AsyncMock()
    sender.send.side_effect = ["ticket-1", None]
    receipts = AsyncMock()
    receipts.stage.side_effect = InstallationStoreUnavailable
    service = SendChatPush(store, sender, "test", clock=lambda: NOW, receipt_store=receipts)
    delivery = AsyncMock()

    await ChatPushConsumer(lambda: service).process(event(), dm_push_key(RECIPIENT), delivery)

    assert sender.send.await_count == 2
    receipts.stage.assert_awaited_once()
    delivery.ack.assert_awaited_once()
    delivery.nack.assert_not_awaited()


@pytest.mark.parametrize(
    ("changes", "key"),
    [
        ({"contentSlice": "🙂" * 41}, dm_push_key(RECIPIENT)),
        ({"contentSlice": None}, dm_push_key(RECIPIENT)),
        ({}, dm_push_key("otra")),
        ({"authorUsername": RECIPIENT}, dm_push_key(RECIPIENT)),
    ],
)
async def test_invalid_events_are_acknowledged_without_sending(changes, key):
    service = AsyncMock()
    message = AsyncMock()
    await ChatPushConsumer(lambda: service).process(event(**changes), key, message)
    service.execute.assert_not_awaited()
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


async def test_mute_or_missing_installations_yields_no_send():
    store = AsyncMock()
    store.dm_tokens.return_value = []
    sender = AsyncMock()
    service = SendChatPush(store, sender, "test", clock=lambda: NOW)
    message = AsyncMock()
    await ChatPushConsumer(lambda: service).process(event(), dm_push_key(RECIPIENT), message)
    sender.send.assert_not_awaited()
    message.ack.assert_awaited_once()


async def test_provider_failure_does_not_retry_or_prevent_other_sends():
    store = AsyncMock()
    store.dm_tokens.return_value = [
        PushDestination(uuid4(), uuid4(), "expo", token) for token in ("fixture-a", "fixture-b")
    ]
    sender = AsyncMock()
    sender.send.side_effect = [TimeoutError(), None]
    service = SendChatPush(store, sender, "test", clock=lambda: NOW)
    message = AsyncMock()
    await ChatPushConsumer(lambda: service).process(event(), dm_push_key(RECIPIENT), message)
    assert sender.send.await_count == 2
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


async def test_binding_reconciliation_uses_exact_keys_and_disables_automatic_rebind():
    from contextlib import asynccontextmanager

    from app.adapter.inbound.messaging.chat_push_bindings import ChatPushBindings

    class Store:
        @asynccontextmanager
        async def dm_binding_plan(self, environment, now):
            assert environment == "test"
            yield {RECIPIENT}, {"viejo"}

    broker = AsyncMock()
    await ChatPushBindings(broker, Store(), "test").reconcile()
    queue = broker.declare_queue.return_value
    queue.bind.assert_awaited_once_with(
        "notifications.message.created.v1", dm_push_key(RECIPIENT), timeout=2, robust=False
    )
    queue.unbind.assert_awaited_once_with(
        "notifications.message.created.v1", dm_push_key("viejo"), timeout=2
    )


async def test_mute_routes_validate_input_and_use_authenticated_owner():
    from httpx import ASGITransport, AsyncClient

    from app.adapter.inbound.web.push_installations import push_installation_api
    from app.application.model.chat_push import PushMute

    store = AsyncMock()
    service = SendChatPush(store, AsyncMock(), "test", clock=lambda: NOW)
    app = push_installation_api(lambda: None, get_chat_push=lambda: service)
    path = "/api/v1/notifications/mutes/user/bruno"
    headers = {"X-Discordia-Username": RECIPIENT, "X-Discordia-Session-Id": str(uuid4())}
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        assert (await client.get(path)).status_code == 401
        invalid = await client.put(path, headers=headers, json={"duration": "7d1h0m"})
        assert invalid.status_code == 422
        store.put_user_mute.assert_not_awaited()
        result = await client.put(path, headers=headers, json={"duration": "0d0h1m"})
        assert result.status_code == 200
        assert result.json() == {"muted": True, "mutedUntil": "2026-11-12T00:01:00Z"}
        store.put_user_mute.assert_awaited_once_with(
            "test", RECIPIENT, "bruno", PushMute(NOW + timedelta(minutes=1))
        )
        store.get_user_mute.return_value = PushMute(None)
        assert (await client.get(path, headers=headers)).json() == {
            "muted": True,
            "mutedUntil": None,
        }
        store.get_user_mute.return_value = None
        assert (await client.get(path, headers=headers)).json() == {
            "muted": False,
            "mutedUntil": None,
        }
        assert (await client.delete(path, headers=headers)).status_code == 204
        store.delete_user_mute.assert_awaited_once_with("test", RECIPIENT, "bruno")


async def test_dispatch_clears_only_the_unregistered_destination():
    expo = PushDestination(uuid4(), uuid4(), "expo", "ExpoPushToken[fixture]")
    invalid = PushDestination(uuid4(), uuid4(), "expo", "ExpoPushToken[invalid]")
    slow = PushDestination(uuid4(), uuid4(), "expo", "ExpoPushToken[slow]")
    store = AsyncMock()
    store.dm_tokens.return_value = [invalid, expo, slow]
    sender = AsyncMock()
    sender.send.side_effect = [UnregisteredPushToken(), None, TimeoutError()]
    service = SendChatPush(store, sender, "test", clock=lambda: NOW)
    message = AsyncMock()
    await ChatPushConsumer(lambda: service).process(event(), dm_push_key(RECIPIENT), message)
    assert [(call.args[0], call.args[1]) for call in sender.send.await_args_list] == [
        ("expo", invalid.token),
        ("expo", expo.token),
        ("expo", slow.token),
    ]
    store.invalidate_destination.assert_awaited_once_with("test", invalid, NOW)
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()
