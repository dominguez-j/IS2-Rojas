from dataclasses import replace
from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.adapter.inbound.web.frames import ack_frame, history_page_payload, message_created_frame
from app.adapter.messaging.contract import DmMessageCreatedEvent, MessageCreatedEvent
from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_DM, MessagePage
from tests.support import stored_message


def test_ack_includes_the_mentions_of_a_channel_message() -> None:
    message = stored_message(
        seq=7,
        channel_id=uuid4(),
        mentions=(
            MentionToken(kind="user", target="mateo"),
            MentionToken(kind="role", target="Moderador"),
        ),
    )

    frame = ack_frame(uuid4(), message)

    assert frame["mentions"] == [
        {"kind": "user", "target": "mateo"},
        {"kind": "role", "target": "Moderador"},
    ]


def test_ack_omits_mentions_when_there_are_none() -> None:
    message = stored_message(seq=7, channel_id=uuid4())

    frame = ack_frame(uuid4(), message)

    assert "mentions" not in frame


def test_history_page_reports_the_max_change_cursor() -> None:
    channel_id = uuid4()
    page = MessagePage(
        items=(
            stored_message(seq=7, channel_id=channel_id, change_seq=12),
            stored_message(seq=8, channel_id=channel_id, change_seq=15),
        ),
        next_before=7,
        next_after=8,
    )

    payload = history_page_payload(page)

    assert payload["nextChangeSeq"] == 15
    assert payload["items"][1]["changeSeq"] == 15


@pytest.mark.parametrize("direct", [False, True])
@pytest.mark.parametrize("confirmed", [False, True])
def test_attachment_metadata_survives_event_dispatch_ack_and_history(
    direct: bool, confirmed: bool
) -> None:
    message = replace(
        stored_message(seq=7, channel_id=uuid4()),
        attachment_upload_id=uuid4(),
        attachment_filename="informe-ñ.pdf",
        attachment_confirmed=confirmed,
    )
    metadata = {"event_id": uuid4(), "occurred_at": datetime.now(UTC)}
    if direct:
        message = replace(message, scope_type=SCOPE_DM)
        event = DmMessageCreatedEvent.from_message(
            message, ("lucia", "mateo"), target_username="mateo", **metadata
        )
    else:
        event = MessageCreatedEvent.from_message(message, **metadata)
    wire = event.model_dump(by_alias=True, mode="json")
    received = type(event).model_validate(wire).to_domain()
    expected = {
        "uploadId": str(message.attachment_upload_id),
        "status": "confirmed" if confirmed else "pending",
        "filename": "informe-ñ.pdf",
    }
    assert ack_frame(uuid4(), message)["attachment"] == expected
    assert message_created_frame(received)["message"]["attachment"] == expected
    page = MessagePage(items=(received,), next_before=None, next_after=None)
    assert history_page_payload(page)["items"][0]["attachment"] == expected

    del wire["message"]["attachmentFilename"]
    wire["message"].pop("attachmentConfirmed", None)
    old_message = type(event).model_validate(wire).to_domain()
    assert "filename" not in ack_frame(uuid4(), old_message)["attachment"]
    assert ack_frame(uuid4(), old_message)["attachment"]["status"] == "pending"
    deleted = replace(received, deleted_at=datetime.now(UTC))
    assert "attachment" not in ack_frame(uuid4(), deleted)
    assert "attachment" not in message_created_frame(deleted)["message"]
