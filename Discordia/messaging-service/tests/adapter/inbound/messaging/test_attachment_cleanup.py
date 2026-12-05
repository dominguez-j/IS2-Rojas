from datetime import UTC, datetime
from unittest.mock import AsyncMock, call
from uuid import uuid4

from app.adapter.inbound.messaging.attachment_cleanup import (
    EXCHANGE,
    RESULT_ROUTE,
    AttachmentCleanupConsumer,
    CloseAttachmentCommand,
)


async def test_cleanup_ack_waits_for_persistent_decision_and_confirmed_reply() -> None:
    effects = AsyncMock()
    effects.close_unlinked_attachment.return_value = "CLOSED"
    effects.publish.return_value = True
    command = CloseAttachmentCommand(
        upload_id=uuid4(),
        actor_id="lucia",
        scope_type="dm",
        scope_id=uuid4(),
        eligible_at=datetime.now(UTC),
    )
    await AttachmentCleanupConsumer(effects, lambda: effects).process(
        command.model_dump_json().encode(), effects
    )
    assert effects.mock_calls == [
        call.close_unlinked_attachment(effects.close_unlinked_attachment.await_args.args[0]),
        call.publish(
            {"upload_id": str(command.upload_id), "result": "CLOSED"},
            exchange=EXCHANGE,
            routing_key=RESULT_ROUTE,
            mandatory=True,
            persist=True,
            content_type="application/json",
            message_id=f"{command.upload_id}:CLOSED",
        ),
        call.ack(),
    ]


async def test_cleanup_leaves_failed_reply_to_bis_recovery() -> None:
    broker, closure, receiver = AsyncMock(), AsyncMock(), AsyncMock()
    closure.close_unlinked_attachment.return_value = "CLOSED"
    broker.publish.return_value = False
    command = CloseAttachmentCommand(
        upload_id=uuid4(),
        actor_id="lucia",
        scope_type="dm",
        scope_id=uuid4(),
        eligible_at=datetime.now(UTC),
    )
    await AttachmentCleanupConsumer(broker, lambda: closure).process(
        command.model_dump_json().encode(), receiver
    )
    receiver.ack.assert_not_awaited()
    receiver.nack.assert_awaited_once_with(requeue=False)
