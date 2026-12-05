from dataclasses import replace
from datetime import UTC, datetime
from unittest.mock import Mock
from uuid import UUID, uuid4

import pytest

from app.application.errors import (
    ChannelAccessDeniedError,
    MessageNotFoundError,
)
from app.application.port.inbound.channel_messaging import DeleteChannelMessageCommand
from app.application.service.delete_channel_message import DeleteChannelMessageService
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    RecordingModerationAuditPublisher,
    RecordingPublisher,
    channel_access,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
SERVER_ID = UUID("5a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d")
FIXED_NOW = datetime(2026, 10, 11, 12, 0, tzinfo=UTC)


async def test_deleting_a_channel_attachment_wakes_physical_deletion_after_logical_delete() -> None:
    repository = FakeMessageRepository()
    message = replace(
        stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", content="hola"),
        attachment_upload_id=uuid4(),
    )
    repository.seed(message)
    publisher = RecordingPublisher()
    dispatch = Mock()

    def wake(message_id: UUID) -> None:
        assert repository.saved[0].id == message_id
        assert repository.saved[0].is_deleted

    dispatch.wake.side_effect = wake
    service = DeleteChannelMessageService(
        repository,
        FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)),
        publisher,
        attachment_deletions=dispatch,
    )
    command = DeleteChannelMessageCommand(message_id=message.id, username="lucia")

    deleted = await service.execute(command)
    assert deleted.is_deleted
    await service.execute(command)
    dispatch.wake.assert_called_once_with(message.id)
    assert publisher.deleted == [deleted]


def _repository() -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", content="hola"))
    return repository


def _service(
    repository: FakeMessageRepository,
    access: FakeChannelAccess | None = None,
    publisher: RecordingPublisher | None = None,
    audit: RecordingModerationAuditPublisher | None = None,
) -> DeleteChannelMessageService:
    return DeleteChannelMessageService(
        repository,
        access or FakeChannelAccess(channel_access(channel_id=CHANNEL_ID, server_id=SERVER_ID)),
        publisher or RecordingPublisher(),
        audit,
        clock=lambda: FIXED_NOW,
    )


@pytest.mark.asyncio
async def test_publishes_the_moderation_audit_event_with_the_server_id() -> None:
    repository = _repository()
    message = repository.saved[0]
    audit = RecordingModerationAuditPublisher()
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            server_id=SERVER_ID,
            permissions=frozenset({"view_channels", "manage_messages"}),
        )
    )

    deleted = await _service(repository, access, audit=audit).execute(
        DeleteChannelMessageCommand(message_id=message.id, username="mateo")
    )

    assert audit.deleted == [(deleted, SERVER_ID)]


@pytest.mark.asyncio
async def test_author_deleting_their_own_message_is_not_audited() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    audit = RecordingModerationAuditPublisher()

    deleted = await _service(repository, publisher=publisher, audit=audit).execute(
        DeleteChannelMessageCommand(message_id=message.id, username="lucia")
    )

    assert publisher.deleted == [deleted]
    assert audit.deleted == []


@pytest.mark.asyncio
async def test_author_with_view_channels_deletes_their_message() -> None:
    repository = _repository()
    message = repository.saved[0]
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    publisher = RecordingPublisher()

    deleted = await _service(repository, access, publisher).execute(
        DeleteChannelMessageCommand(message_id=message.id, username="lucia")
    )

    assert deleted.is_deleted is True
    assert deleted.deleted_by == "lucia"
    assert deleted.deleted_at == FIXED_NOW
    assert access.calls == [(CHANNEL_ID, "lucia")]
    assert publisher.deleted == [deleted]


@pytest.mark.asyncio
async def test_author_without_view_channels_cannot_delete() -> None:
    repository = _repository()
    message = repository.saved[0]
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"send_messages"}),
        )
    )
    publisher = RecordingPublisher()

    with pytest.raises(ChannelAccessDeniedError):
        await _service(repository, access, publisher).execute(
            DeleteChannelMessageCommand(message_id=message.id, username="lucia")
        )

    assert repository.saved[0].is_deleted is False
    assert publisher.deleted == []
    assert access.calls == [(CHANNEL_ID, "lucia")]


@pytest.mark.asyncio
async def test_moderator_with_manage_messages_deletes_someone_elses_message() -> None:
    repository = _repository()
    message = repository.saved[0]
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"view_channels", "manage_messages"}),
        )
    )
    publisher = RecordingPublisher()

    deleted = await _service(repository, access, publisher).execute(
        DeleteChannelMessageCommand(message_id=message.id, username="mateo")
    )

    assert deleted.is_deleted is True
    assert deleted.deleted_by == "mateo"
    assert access.calls == [(CHANNEL_ID, "mateo")]
    assert publisher.deleted == [deleted]


@pytest.mark.asyncio
async def test_moderator_without_view_channels_cannot_delete() -> None:
    repository = _repository()
    message = repository.saved[0]
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"manage_messages"}),
        )
    )
    publisher = RecordingPublisher()

    with pytest.raises(ChannelAccessDeniedError):
        await _service(repository, access, publisher).execute(
            DeleteChannelMessageCommand(message_id=message.id, username="mateo")
        )

    assert repository.saved[0].is_deleted is False
    assert publisher.deleted == []
    assert access.calls == [(CHANNEL_ID, "mateo")]


@pytest.mark.asyncio
async def test_rejects_a_member_without_permission() -> None:
    repository = _repository()
    message = repository.saved[0]
    access = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID, permissions=frozenset({"view_channels"}))
    )
    publisher = RecordingPublisher()

    with pytest.raises(ChannelAccessDeniedError):
        await _service(repository, access, publisher).execute(
            DeleteChannelMessageCommand(message_id=message.id, username="mateo")
        )

    assert repository.saved[0].is_deleted is False
    assert publisher.deleted == []


@pytest.mark.asyncio
async def test_unknown_message_raises_not_found() -> None:
    with pytest.raises(MessageNotFoundError):
        await _service(FakeMessageRepository()).execute(
            DeleteChannelMessageCommand(message_id=uuid4(), username="lucia")
        )


@pytest.mark.asyncio
async def test_already_deleted_is_idempotent_and_does_not_republish() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=1,
            channel_id=CHANNEL_ID,
            author="lucia",
            deleted_at=FIXED_NOW,
        )
    )
    message = repository.saved[0]
    publisher = RecordingPublisher()
    audit = RecordingModerationAuditPublisher()

    deleted = await _service(repository, publisher=publisher, audit=audit).execute(
        DeleteChannelMessageCommand(message_id=message.id, username="lucia")
    )

    assert deleted.is_deleted is True
    assert publisher.deleted == []
    assert audit.deleted == []
