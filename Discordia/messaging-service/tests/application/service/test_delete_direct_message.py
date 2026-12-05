from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.application.errors import MessageAccessDeniedError, MessageNotFoundError
from app.application.port.inbound.direct_messages import DeleteDirectMessageCommand
from app.application.service.delete_direct_message import DeleteDirectMessageService
from tests.support import (
    FakeDmConversationRepository,
    FakeMessageRepository,
    RecordingPublisher,
    stored_dm_message,
    stored_message,
)

DELETED_AT = datetime(2026, 10, 23, 12, 0, tzinfo=UTC)


def _service(
    repository: FakeMessageRepository,
    conversations: FakeDmConversationRepository,
    *,
    publisher: RecordingPublisher | None = None,
) -> DeleteDirectMessageService:
    return DeleteDirectMessageService(
        repository,
        conversations,
        publisher or RecordingPublisher(),
        clock=lambda: DELETED_AT,
    )


@pytest.mark.asyncio
async def test_the_author_deletes_the_message_and_it_is_published() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(seq=1, conversation_id=conversation.id, author="lucia")
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, conversations, publisher=publisher)

    deleted = await service.execute(DeleteDirectMessageCommand(message.id, "Lucia"))

    assert deleted.is_deleted is True
    assert deleted.deleted_at == DELETED_AT
    assert deleted.deleted_by == "lucia"
    assert publisher.dm_deleted == [(deleted, ("lucia", "mateo"))]


@pytest.mark.asyncio
async def test_repeated_delete_is_idempotent_and_does_not_publish_again() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(
        seq=1,
        conversation_id=conversation.id,
        author="lucia",
        deleted_at=datetime.now(UTC),
    )
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, conversations, publisher=publisher)

    deleted = await service.execute(DeleteDirectMessageCommand(message.id, "lucia"))

    assert deleted == message
    assert publisher.dm_deleted == []


@pytest.mark.asyncio
async def test_only_the_author_can_delete() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    message = stored_dm_message(seq=1, conversation_id=conversation.id, author="mateo")
    repository.seed(message)
    service = _service(repository, conversations)

    with pytest.raises(MessageAccessDeniedError):
        await service.execute(DeleteDirectMessageCommand(message.id, "lucia"))


@pytest.mark.asyncio
async def test_rejects_missing_channel_or_orphan_messages() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    channel_message = stored_message(seq=1, channel_id=uuid4(), author="lucia")
    orphan_dm = stored_dm_message(
        seq=2,
        conversation_id=uuid4(),
        author="lucia",
    )
    repository.seed(channel_message, orphan_dm)
    service = _service(repository, conversations)

    for message_id in (uuid4(), channel_message.id, orphan_dm.id):
        with pytest.raises(MessageNotFoundError):
            await service.execute(DeleteDirectMessageCommand(message_id, "lucia"))
