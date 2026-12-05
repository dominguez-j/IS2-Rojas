import json
from types import SimpleNamespace
from unittest.mock import AsyncMock, Mock, call
from uuid import uuid4

import pytest
from faststream.rabbit import RabbitBroker

from app.adapter.inbound.messaging.attachment_confirmation import AttachmentConfirmationConsumer
from app.adapter.messaging.attachment_confirmation_contract import AttachmentUploadConfirmed
from app.application.service.confirm_message_attachment import ConfirmMessageAttachmentService


@pytest.fixture
def delivery() -> tuple[dict[str, object], Mock]:
    identity = str(uuid4())
    payload: dict[str, object] = {
        "event_type": "MessageAttachmentUploadConfirmed.v1",
        "event_id": identity,
        "upload_id": identity,
        "generation": 12345678901234567,
        "confirmed_at": "2026-11-19T10:00:00.123456Z",
    }
    message = Mock(
        raw_message=SimpleNamespace(message_id=identity, redelivered=False),
        ack=AsyncMock(),
        nack=AsyncMock(),
    )
    return payload, message


@pytest.mark.parametrize("outcome", ["APPLIED", "DUPLICATE", "IGNORED", "CONFLICT"])
async def test_ack_after_durable_decision(delivery, outcome):
    payload, message = delivery
    repository = Mock(confirm_attachment=AsyncMock(return_value=outcome))
    effects = Mock(repository=repository, message=message)
    consumer = AttachmentConfirmationConsumer(
        RabbitBroker(), lambda: ConfirmMessageAttachmentService(repository)
    )
    body = json.dumps(payload).encode()
    await consumer.process(body, message)
    event = AttachmentUploadConfirmed.model_validate_json(body)
    assert effects.mock_calls == [
        call.repository.confirm_attachment(event.upload_id, event.generation, event.confirmed_at),
        call.message.ack(),
    ]


@pytest.mark.parametrize("redelivered", [False, True])
@pytest.mark.parametrize("missing", [False, True])
async def test_unresolved_delivery_gets_at_most_one_hot_retry(delivery, redelivered, missing):
    payload, message = delivery
    message.raw_message.redelivered = redelivered
    confirm = AsyncMock(
        return_value="MISSING", side_effect=None if missing else RuntimeError("rollback")
    )
    repository = Mock(confirm_attachment=confirm)
    consumer = AttachmentConfirmationConsumer(
        RabbitBroker(), lambda: ConfirmMessageAttachmentService(repository)
    )
    await consumer.process(json.dumps(payload).encode(), message)
    message.ack.assert_not_awaited()
    message.nack.assert_awaited_once_with(requeue=not redelivered)


@pytest.mark.parametrize(
    ("field", "value"),
    [
        ("generation", "3"),
        ("generation", 2**63),
        ("generation", 0),
        ("event_type", "MessageAttachmentUploadConfirmed.v2"),
        ("event_id", str(uuid4())),
        ("upload_id", "invalid"),
        ("confirmed_at", "2026-11-19T10:00:00.1234567Z"),
        ("confirmed_at", "2026-11-19T10:00:00-03:00"),
        ("confirmed_at", 1_800_000_000),
        ("message_id", str(uuid4())),
    ],
)
async def test_invalid_deliveries_are_rejected_without_a_database_call(delivery, field, value):
    payload, message = delivery
    if field == "message_id":
        message.raw_message.message_id = value
    else:
        payload[field] = value
    provider = Mock()
    await AttachmentConfirmationConsumer(RabbitBroker(), provider).process(
        json.dumps(payload).encode(), message
    )
    provider.assert_not_called()
    message.nack.assert_awaited_once_with(requeue=False)
