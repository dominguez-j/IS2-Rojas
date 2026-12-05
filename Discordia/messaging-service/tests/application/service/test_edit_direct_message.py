from dataclasses import replace
from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.application.errors import (
    InvalidMessageContentError,
    MessageAccessDeniedError,
    MessageNotFoundError,
    MessageTooLongError,
)
from app.application.port.inbound.direct_messages import EditDirectMessageCommand
from app.application.service.edit_direct_message import EditDirectMessageService
from tests.support import (
    FakeDmConversationRepository,
    FakeMessageRepository,
    RecordingPublisher,
    stored_dm_message,
    stored_message,
)

EDITED_AT = datetime(2026, 10, 22, 12, 0, tzinfo=UTC)


async def test_edit_can_remove_all_dm_text_when_an_attachment_remains() -> None:
    repository, conversations = FakeMessageRepository(), FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    upload_id = uuid4()
    message = replace(
        stored_dm_message(seq=1, conversation_id=conversation.id, author="lucia", content="hola"),
        attachment_upload_id=upload_id,
    )
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, conversations, publisher=publisher)
    command = EditDirectMessageCommand(message.id, "lucia", " \t")
    edited = await service.execute(command)
    assert await service.execute(command) == edited
    assert edited.content == ""
    assert edited.attachment_upload_id == upload_id
    assert publisher.dm_updated == [(edited, ("lucia", "mateo"))]


def _service(
    repository: FakeMessageRepository,
    conversations: FakeDmConversationRepository,
    *,
    publisher: RecordingPublisher | None = None,
    max_length: int = 2000,
) -> EditDirectMessageService:
    return EditDirectMessageService(
        repository,
        conversations,
        publisher or RecordingPublisher(),
        max_length=max_length,
        clock=lambda: EDITED_AT,
    )


@pytest.mark.asyncio
async def test_the_author_edits_the_message_and_it_is_published() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(
        seq=1,
        conversation_id=conversation.id,
        author="lucia",
        content="hola",
    )
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, conversations, publisher=publisher)

    edited = await service.execute(EditDirectMessageCommand(message.id, "Lucia", "hola, editado"))

    assert edited.content == "hola, editado"
    assert edited.edited_at == EDITED_AT
    assert edited.seq == message.seq
    assert publisher.dm_updated == [(edited, ("lucia", "mateo"))]


@pytest.mark.asyncio
async def test_saving_the_same_content_does_not_mark_or_publish_the_edit() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(seq=1, conversation_id=conversation.id, author="lucia")
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, conversations, publisher=publisher)

    edited = await service.execute(EditDirectMessageCommand(message.id, "lucia", "hola"))

    assert edited == message
    assert publisher.dm_updated == []


@pytest.mark.asyncio
async def test_only_the_author_can_edit() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(seq=1, conversation_id=conversation.id, author="mateo")
    repository.seed(message)
    service = _service(repository, conversations)

    with pytest.raises(MessageAccessDeniedError):
        await service.execute(EditDirectMessageCommand(message.id, "lucia", "otro"))


@pytest.mark.asyncio
async def test_rejects_missing_channel_or_deleted_messages() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    channel_message = stored_message(seq=1, channel_id=uuid4(), author="lucia")
    deleted_message = stored_dm_message(
        seq=2,
        conversation_id=conversation.id,
        author="lucia",
        deleted_at=datetime.now(UTC),
    )
    repository.seed(channel_message, deleted_message)
    service = _service(repository, conversations)

    for message_id in (uuid4(), channel_message.id, deleted_message.id):
        with pytest.raises(MessageNotFoundError):
            await service.execute(EditDirectMessageCommand(message_id, "lucia", "otro"))


@pytest.mark.asyncio
async def test_rejects_invalid_content() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(seq=1, conversation_id=conversation.id, author="lucia")
    repository.seed(message)
    service = _service(repository, conversations, max_length=5)

    with pytest.raises(InvalidMessageContentError):
        await service.execute(EditDirectMessageCommand(message.id, "lucia", "   "))
    with pytest.raises(MessageTooLongError):
        await service.execute(EditDirectMessageCommand(message.id, "lucia", "123456"))
