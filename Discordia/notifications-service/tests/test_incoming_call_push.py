import json
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.inbound.messaging.incoming_call import IncomingCallConsumer
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushDestination, UnregisteredPushToken
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable
from app.application.service.incoming_call_push import SendIncomingCallPush

NOW = datetime(2026, 12, 3, tzinfo=UTC)


def ringing_event(call):
    return {
        "eventId": str(call.call_id),
        "source": "voice",
        "type": "call-ringing",
        "version": 1,
        "payload": {
            "callId": str(call.call_id),
            "caller": call.caller,
            "recipient": call.recipient_username,
            "video": call.video,
            "occurredAt": (call.expires_at - timedelta(seconds=30)).isoformat(),
            "expiresAt": call.expires_at.isoformat(),
        },
    }


@pytest.mark.parametrize("mismatch", [False, True])
async def test_consumer_validates_the_event_and_acks(mismatch):
    call = IncomingCallPush(uuid4(), "alice", "reader", True, NOW + timedelta(seconds=30))
    data = ringing_event(call)
    if mismatch:
        data["eventId"] = str(uuid4())
    service, message = AsyncMock(), AsyncMock()
    await IncomingCallConsumer(lambda: service).process(json.dumps(data).encode(), message)
    if mismatch:
        service.execute.assert_not_awaited()
    else:
        service.execute.assert_awaited_once_with(call)
    message.ack.assert_awaited_once()


async def test_no_database_work_for_expired_calls_and_requeue_on_database_failure():
    call = IncomingCallPush(uuid4(), "alice", "reader", False, NOW)
    store, sender, message = AsyncMock(), AsyncMock(), AsyncMock()
    handler = SendIncomingCallPush(store, sender, "test", clock=lambda: NOW)
    await handler.execute(call)
    store.call_tokens.assert_not_awaited()
    sender.send.assert_not_awaited()

    store.call_tokens.side_effect = InstallationStoreUnavailable
    call = IncomingCallPush(uuid4(), "alice", "reader", False, NOW + timedelta(seconds=30))
    await IncomingCallConsumer(lambda: handler).process(
        json.dumps(ringing_event(call)).encode(), message
    )
    message.nack.assert_awaited_once_with(requeue=True)
    message.ack.assert_not_awaited()


async def test_unregistered_generation_is_invalidated_and_accepted_ticket_is_tracked():
    call = IncomingCallPush(uuid4(), "alice", "reader", True, NOW + timedelta(seconds=30))
    dropped = PushDestination(uuid4(), uuid4(), "expo", "fixture-old")
    accepted = PushDestination(uuid4(), uuid4(), "expo", "fixture-active")
    store, sender, receipts, dispatch = AsyncMock(), AsyncMock(), AsyncMock(), AsyncMock()
    store.call_tokens.return_value = [dropped, accepted]
    store.claim_call_delivery.return_value = True
    sender.send.side_effect = [UnregisteredPushToken, "ticket"]
    task_id = uuid4()
    receipts.stage.return_value = task_id
    service = SendIncomingCallPush(
        store,
        sender,
        "test",
        clock=lambda: NOW,
        receipt_store=receipts,
        dispatch_receipt=dispatch,
    )

    await service.execute(call)

    store.invalidate_destination.assert_awaited_once_with("test", dropped, NOW)
    tracked = receipts.stage.await_args.args[0]
    assert (tracked.ticket_id, tracked.destination_id, tracked.generation) == (
        "ticket",
        accepted.installation_id,
        accepted.version,
    )
    dispatch.assert_awaited_once_with(task_id)
