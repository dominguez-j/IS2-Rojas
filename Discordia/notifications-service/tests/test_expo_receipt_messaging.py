import json
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import pytest

from app.adapter.inbound.messaging.expo_receipts import ExpoReceiptMessaging
from app.application.port.outbound.expo_receipts import ExpoReceiptDispatch
from app.application.service import expo_receipt_dispatch
from app.application.service.expo_receipt_dispatch import ExpoReceiptDispatcher
from app.application.service.expo_receipts import ExpoReceiptWork

NOW = datetime(2026, 12, 2, tzinfo=UTC)


async def test_setup_binds_the_ready_queue_and_uses_fixed_ttl_backoff():
    broker = AsyncMock()
    declared = AsyncMock()
    broker.declare_queue.return_value = declared
    await ExpoReceiptMessaging(broker).setup()

    exchange = broker.declare_exchange.await_args.args[0]
    assert exchange.name == "notifications.expo.receipts"
    declared.bind.assert_awaited_once_with(
        broker.declare_exchange.return_value, routing_key="expo.receipt.check.v1"
    )
    ready, *delayed = [call.args[0] for call in broker.declare_queue.await_args_list]
    assert ready.name == "notifications.expo.receipt.check.v1"
    assert [queue.arguments["x-message-ttl"] for queue in delayed] == [
        900_000,
        1_800_000,
        3_600_000,
    ]
    assert all(queue.arguments["x-dead-letter-exchange"] == exchange.name for queue in delayed)
    assert all(
        queue.arguments["x-dead-letter-routing-key"] == "expo.receipt.check.v1" for queue in delayed
    )


@pytest.mark.parametrize(("minutes", "delay"), [(15, 900), (30, 1800), (60, 3600), (0, None)])
async def test_publishes_only_task_identity_to_the_delayed_or_ready_route(minutes, delay):
    broker = AsyncMock()
    messaging = ExpoReceiptMessaging(broker, clock=lambda: NOW)
    dispatch = ExpoReceiptDispatch(uuid4(), 1, NOW + timedelta(minutes=minutes), uuid4())
    await messaging.publish(dispatch)

    args, kwargs = broker.publish.await_args
    assert json.loads(args[0]) == {"taskId": str(dispatch.task_id), "attempt": 1}
    assert kwargs["persist"] is True and kwargs["mandatory"] is True
    if delay is None:
        assert kwargs["exchange"].name == "notifications.expo.receipts"
        assert kwargs["routing_key"] == "expo.receipt.check.v1"
    else:
        assert kwargs["queue"] == f"notifications.expo.receipt.check.v1.wait.{delay}s"


async def test_initial_dispatch_is_confirmed_only_when_the_broker_accepts_it():
    broker, outbox = AsyncMock(), AsyncMock()
    dispatch = ExpoReceiptDispatch(uuid4(), 1, NOW + timedelta(minutes=15), uuid4())
    outbox.claim_dispatch.return_value = dispatch
    broker.publish.side_effect = [False, True]
    messaging = ExpoReceiptMessaging(broker, clock=lambda: NOW)
    dispatcher = ExpoReceiptDispatcher(outbox, messaging.publish, clock=lambda: NOW)

    assert not await dispatcher.dispatch(dispatch.task_id)
    outbox.release_dispatch.assert_awaited_once_with(dispatch)
    outbox.confirm_dispatch.assert_not_awaited()
    assert await dispatcher.dispatch(dispatch.task_id)
    outbox.confirm_dispatch.assert_awaited_once_with(dispatch, NOW)


async def test_consumer_saves_next_attempt_before_publishing_and_acknowledging():
    from app.application.port.outbound.expo_receipts import ExpoReceiptClaim

    task_id = uuid4()
    claim = ExpoReceiptClaim(task_id, "ticket", uuid4(), 1, NOW + timedelta(hours=24))
    store, reader, dispatcher, message = AsyncMock(), AsyncMock(), AsyncMock(), AsyncMock()
    store.claim.return_value = claim
    reader.get_receipts.return_value = {}
    work = ExpoReceiptWork(store, reader, clock=lambda: NOW)

    async def republish(_):
        store.reschedule.assert_awaited_once_with(claim, NOW + timedelta(minutes=30), NOW)
        message.ack.assert_not_awaited()

    dispatcher.dispatch.side_effect = republish
    await ExpoReceiptMessaging(AsyncMock()).process(
        json.dumps({"taskId": str(task_id), "attempt": 1}).encode(),
        message,
        lambda: (work, dispatcher),
    )

    reader.get_receipts.assert_awaited_once_with(["ticket"])
    dispatcher.dispatch.assert_awaited_once_with(task_id)
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


async def test_consumer_rejects_invalid_contract_and_requeues_technical_failure():
    messaging = ExpoReceiptMessaging(AsyncMock())
    bad, interrupted = AsyncMock(), AsyncMock()
    get_runtime = Mock()
    await messaging.process(b'{"attempt": 6}', bad, get_runtime)
    bad.ack.assert_awaited_once()
    get_runtime.assert_not_called()

    worker, dispatcher = AsyncMock(), AsyncMock()
    worker.execute.side_effect = ConnectionError
    await messaging.process(
        json.dumps({"taskId": str(uuid4()), "attempt": 2}).encode(),
        interrupted,
        lambda: (worker, dispatcher),
    )
    interrupted.ack.assert_not_awaited()
    interrupted.nack.assert_awaited_once_with(requeue=True)
    dispatcher.dispatch.assert_not_awaited()


async def test_recovery_reuses_persisted_attempt_and_reports_failed_publication():
    outbox, publish = AsyncMock(), AsyncMock()
    task_id = uuid4()
    claim = ExpoReceiptDispatch(task_id, 3, NOW, uuid4())
    outbox.close_unrecoverable.return_value = []
    outbox.recovery_candidates.side_effect = [[task_id], []]
    outbox.claim_dispatch.return_value = claim
    publish.side_effect = ConnectionError
    dispatcher = ExpoReceiptDispatcher(outbox, publish, clock=lambda: NOW)

    assert not await dispatcher.recover()
    outbox.claim_dispatch.assert_awaited_once_with(task_id, NOW, recovery=True)
    publish.assert_awaited_once_with(claim)
    outbox.release_dispatch.assert_awaited_once_with(claim)


async def test_recovery_retries_failed_round_then_waits_for_the_next_utc_window(monkeypatch):
    now = NOW + timedelta(hours=3)
    dispatcher = ExpoReceiptDispatcher(AsyncMock(), AsyncMock(), clock=lambda: now)
    recover = AsyncMock(side_effect=[False, True])
    monkeypatch.setattr(dispatcher, "recover", recover)
    delays = []

    async def sleep(seconds):
        nonlocal now
        delays.append(seconds)
        now += timedelta(seconds=seconds)
        if len(delays) == 2:
            raise StopAsyncIteration

    monkeypatch.setattr(expo_receipt_dispatch, "sleep", sleep)
    with pytest.raises(StopAsyncIteration):
        await dispatcher.run_recovery()

    assert delays == [120, 9 * 3600 - 120]
    assert recover.await_count == 2
