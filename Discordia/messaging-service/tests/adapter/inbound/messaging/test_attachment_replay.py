from datetime import UTC, datetime
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.inbound.messaging.attachment_replay import REQUEST_ROUTE, AttachmentReplayWorker
from app.adapter.outbound.persistence.attachment_replay_repository import ConfirmationReplayClaim


@pytest.mark.parametrize("confirmed", [False, True, TimeoutError()])
async def test_replay_waits_for_publisher_confirm_before_rescheduling(confirmed):
    cutoff = datetime.now(UTC)
    claim = ConfirmationReplayClaim(uuid4(), uuid4(), cutoff)
    repository = AsyncMock()
    repository.claim_confirmations.return_value = [claim]
    broker = AsyncMock()
    if isinstance(confirmed, TimeoutError):
        broker.publish.side_effect = confirmed
    else:
        broker.publish.return_value = confirmed
    worker = AttachmentReplayWorker(broker, repository, None, confirmations_enabled=True)

    await worker._dispatch_confirmations(cutoff)

    publish = broker.publish.await_args
    assert publish.kwargs["routing_key"] == REQUEST_ROUTE
    assert publish.kwargs["message_id"] == str(claim.upload_id)
    assert publish.kwargs["mandatory"] and publish.kwargs["persist"]
    if confirmed is True:
        repository.mark_requested.assert_awaited_once_with(claim, cutoff)
    else:
        repository.mark_requested.assert_not_awaited()
