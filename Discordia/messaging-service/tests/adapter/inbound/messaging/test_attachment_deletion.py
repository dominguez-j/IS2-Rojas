from datetime import UTC, datetime
from types import SimpleNamespace
from unittest.mock import AsyncMock, Mock, call
from uuid import uuid4

from app.adapter.inbound.messaging import attachment_deletion


def _deletion(*, confirmed_at=None):
    return SimpleNamespace(
        deletion_id=uuid4(),
        upload_id=uuid4(),
        message_id=uuid4(),
        actor_id="lucia",
        scope_type="dm",
        scope_id=uuid4(),
        confirmed_at=confirmed_at,
    )


async def test_weekly_dispatch_warns_about_every_claimed_deletion_before_publication(monkeypatch):
    now = datetime.now(UTC)
    rows = [_deletion(), _deletion(confirmed_at=now)]
    logger = Mock()
    monkeypatch.setattr(attachment_deletion, "log", logger)
    broker = AsyncMock()
    broker.publish.side_effect = RuntimeError("Broker unavailable")
    repository = AsyncMock()
    repository.claim.return_value = rows

    await attachment_deletion.AttachmentDeletionWorker(broker, repository)._dispatch(None, now)

    assert logger.warning.call_args_list == [
        call(
            "attachment_deletion_weekly_pending",
            deletion_id=str(row.deletion_id),
            upload_id=str(row.upload_id),
            message_id=str(row.message_id),
            publication_confirmed=row.confirmed_at is not None,
        )
        for row in rows
    ] + [call("attachment_deletion_dispatch_pending", error_type="RuntimeError")]


async def test_immediate_dispatch_has_no_weekly_warning(monkeypatch):
    logger = Mock()
    monkeypatch.setattr(attachment_deletion, "log", logger)
    broker = AsyncMock()
    broker.publish.return_value = True
    repository = AsyncMock()
    row = _deletion()
    repository.claim.return_value = [row]

    await attachment_deletion.AttachmentDeletionWorker(broker, repository)._dispatch(
        row.message_id, None
    )

    repository.confirm.assert_awaited_once_with(row)
    logger.warning.assert_not_called()


async def test_replay_keeps_the_original_deletion_identity_and_uses_confirmed_only():
    cutoff = datetime.now(UTC)
    row = _deletion(confirmed_at=cutoff)
    repository = AsyncMock()
    repository.claim.return_value = [row]
    broker = AsyncMock()
    broker.publish.return_value = True
    worker = attachment_deletion.AttachmentDeletionWorker(broker, repository, replay_enabled=True)

    await worker.replay_confirmed(cutoff)

    repository.claim.assert_awaited_once_with(None, cutoff, confirmed=True)
    assert broker.publish.await_args.kwargs["message_id"] == str(row.deletion_id)
    assert broker.publish.await_args.args[0]["deletion_id"] == str(row.deletion_id)
    repository.confirm.assert_awaited_once_with(row)

    repository.claim.reset_mock()
    repository.claim.return_value = []
    await worker._dispatch(None, cutoff)
    repository.claim.assert_awaited_once_with(None, cutoff, confirmed=False)
