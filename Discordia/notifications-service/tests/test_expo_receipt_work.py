from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import pytest

from app.application.port.outbound.expo_receipts import ExpoReceiptClaim, ExpoReceiptLookupError
from app.application.service import expo_receipts
from app.application.service.expo_receipts import ExpoReceiptWork

NOW = datetime(2026, 12, 2, tzinfo=UTC)


@pytest.mark.parametrize(("attempt", "minutes"), [(1, 30), (2, 60), (3, 60), (4, 60)])
async def test_missing_receipt_reschedules_with_bounded_backoff(attempt, minutes):
    claim = ExpoReceiptClaim(uuid4(), "ticket", uuid4(), attempt, NOW + timedelta(hours=24))
    store = AsyncMock()
    store.claim.return_value = claim
    reader = AsyncMock()
    reader.get_receipts.return_value = {}
    work = ExpoReceiptWork(store, reader, clock=lambda: NOW)

    await work.execute(claim.task_id, attempt)

    store.reschedule.assert_awaited_once_with(claim, NOW + timedelta(minutes=minutes), NOW)
    store.finish.assert_not_awaited()


async def test_exhausted_attempt_warns_only_after_committed_resolution(monkeypatch):
    claim = ExpoReceiptClaim(uuid4(), "ticket", uuid4(), 5, NOW + timedelta(hours=24))
    store = AsyncMock()
    store.claim.return_value = claim
    store.finish.side_effect = [False, True]
    reader = AsyncMock()
    reader.get_receipts.side_effect = ExpoReceiptLookupError("timeout", retryable=True)
    logger = Mock()
    monkeypatch.setattr(expo_receipts, "log", logger)
    work = ExpoReceiptWork(store, reader, clock=lambda: NOW)

    await work.execute(claim.task_id, 5)
    logger.warning.assert_not_called()
    await work.execute(claim.task_id, 5)

    logger.warning.assert_called_once_with(
        "push.expo.receipt_attempts_exhausted",
        task_id=str(claim.task_id),
        attempt=5,
        reason="timeout",
    )
    store.finish.assert_awaited_with(claim, "exhausted", NOW)
    store.reschedule.assert_not_awaited()


async def test_missing_receipt_near_expiry_does_not_schedule_again():
    claim = ExpoReceiptClaim(uuid4(), "ticket", uuid4(), 1, NOW + timedelta(minutes=10))
    store = AsyncMock()
    store.claim.return_value = claim
    reader = AsyncMock()
    reader.get_receipts.return_value = {}
    work = ExpoReceiptWork(store, reader, clock=lambda: NOW)

    await work.execute(claim.task_id, 1)

    store.finish.assert_awaited_once_with(claim, "expired", NOW)
    store.reschedule.assert_not_awaited()


async def test_definitive_request_rejection_does_not_retry_or_invalidate():
    claim = ExpoReceiptClaim(uuid4(), "ticket", uuid4(), 1, NOW + timedelta(hours=24))
    store = AsyncMock()
    store.claim.return_value = claim
    reader = AsyncMock()
    reader.get_receipts.side_effect = ExpoReceiptLookupError("http_rejected", retryable=False)
    work = ExpoReceiptWork(store, reader, clock=lambda: NOW)

    await work.execute(claim.task_id, 1)

    store.finish.assert_awaited_once_with(claim, "failed", NOW)
    store.reschedule.assert_not_awaited()
