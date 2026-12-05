from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.application.errors import (
    CannotMessageSelfError,
    DmBlockedError,
    DmPolicyUnavailableError,
    InvalidMessageContentError,
    InvalidRecipientError,
    MessageTooLongError,
    NonceConflictError,
    RecipientNotFoundError,
)
from app.application.model.dm_conversation import conversation_id_for
from app.application.model.message import SCOPE_CHANNEL, Message
from app.application.port.inbound.direct_messages import SendDirectMessageCommand
from app.application.service.send_direct_message import SendDirectMessageService
from tests.support import (
    FakeDmConversationRepository,
    FakeDmPolicy,
    FakeMessageRepository,
    RecordingPublisher,
)


def _service(
    repository: FakeMessageRepository,
    *,
    dm_policy: FakeDmPolicy | None = None,
    conversations: FakeDmConversationRepository | None = None,
    publisher: RecordingPublisher | None = None,
    max_length: int = 2000,
) -> SendDirectMessageService:
    return SendDirectMessageService(
        repository,
        conversations or FakeDmConversationRepository(),
        dm_policy or FakeDmPolicy(),
        publisher or RecordingPublisher(),
        max_length=max_length,
        clock=lambda: datetime(2026, 10, 20, 12, 0, tzinfo=UTC),
    )


@pytest.mark.asyncio
async def test_first_message_creates_the_conversation_and_publishes_to_both() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    dm_policy = FakeDmPolicy()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        dm_policy=dm_policy,
        conversations=conversations,
        publisher=publisher,
    )

    message = await service.execute(SendDirectMessageCommand("Lucia", "Mateo", "hola", uuid4()))

    assert message.scope_id == conversation_id_for("lucia", "mateo")
    assert message.author_username == "lucia"
    assert message.seq == 1
    assert message.scope_type == "dm"
    assert repository.saved == [message]
    assert dm_policy.calls == [("lucia", "mateo")]
    assert publisher.dm_published == [(message, ("lucia", "mateo"))]
    assert conversations.conversations[message.scope_id].includes("mateo")


@pytest.mark.asyncio
@pytest.mark.parametrize("content", ["", " \t", "hola"])
async def test_sends_a_direct_attachment_with_or_without_text(content: str) -> None:
    upload_id = uuid4()
    repository, publisher = FakeMessageRepository(), RecordingPublisher()
    service = _service(repository, publisher=publisher)
    command = SendDirectMessageCommand(
        "lucia", "mateo", content, uuid4(), attachment_upload_id=upload_id
    )
    message = await service.execute(command)
    assert await service.execute(command) == message
    assert message.content == (content if content.strip() else "")
    assert message.attachment_upload_id == upload_id
    assert publisher.dm_published == [(message, ("lucia", "mateo"))]


@pytest.mark.asyncio
async def test_second_message_reuses_the_same_conversation() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    service = _service(repository, conversations=conversations)

    first = await service.execute(SendDirectMessageCommand("lucia", "mateo", "hola", uuid4()))
    second = await service.execute(SendDirectMessageCommand("mateo", "Lucia", "qué tal", uuid4()))

    assert first.scope_id == second.scope_id
    assert len(conversations.conversations) == 1


@pytest.mark.asyncio
async def test_repeated_nonce_returns_the_existing_message_without_publishing_again() -> None:
    repository = FakeMessageRepository()
    dm_policy = FakeDmPolicy()
    publisher = RecordingPublisher()
    service = _service(repository, dm_policy=dm_policy, publisher=publisher)
    nonce = uuid4()
    command = SendDirectMessageCommand("lucia", "mateo", "hola", nonce)

    first = await service.execute(command)
    second = await service.execute(command)

    assert first == second
    assert len(repository.saved) == 1
    assert len(publisher.dm_published) == 1
    assert dm_policy.calls == [("lucia", "mateo")]


@pytest.mark.asyncio
async def test_reusing_a_nonce_in_another_scope_returns_conflict() -> None:
    repository = FakeMessageRepository()
    nonce = uuid4()
    channel_message = Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=uuid4(),
        author_username="lucia",
        content="hola",
        created_at=datetime.now(UTC),
        nonce=nonce,
    )
    await repository.save(channel_message)
    service = _service(repository)

    with pytest.raises(NonceConflictError):
        await service.execute(SendDirectMessageCommand("lucia", "mateo", "hola", nonce))


@pytest.mark.asyncio
async def test_rejects_sending_to_self() -> None:
    repository = FakeMessageRepository()
    dm_policy = FakeDmPolicy()
    service = _service(repository, dm_policy=dm_policy)

    with pytest.raises(CannotMessageSelfError):
        await service.execute(SendDirectMessageCommand("lucia", "LUCIA", "hola", uuid4()))

    assert repository.saved == []
    assert dm_policy.calls == []


@pytest.mark.asyncio
async def test_rejects_a_blocked_contact_before_creating_the_conversation() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        dm_policy=FakeDmPolicy(blocked=True),
        conversations=conversations,
        publisher=publisher,
    )

    with pytest.raises(DmBlockedError):
        await service.execute(SendDirectMessageCommand("lucia", "mateo", "hola", uuid4()))

    assert repository.saved == []
    assert conversations.conversations == {}
    assert publisher.dm_published == []


@pytest.mark.asyncio
async def test_rejects_a_missing_recipient() -> None:
    repository = FakeMessageRepository()
    service = _service(repository, dm_policy=FakeDmPolicy(exists=False))

    with pytest.raises(RecipientNotFoundError):
        await service.execute(SendDirectMessageCommand("lucia", "fantasma", "hola", uuid4()))

    assert repository.saved == []


@pytest.mark.asyncio
async def test_fails_closed_when_the_lookup_is_unavailable() -> None:
    repository = FakeMessageRepository()
    service = _service(
        repository,
        dm_policy=FakeDmPolicy(error=DmPolicyUnavailableError("sin user-service")),
    )

    with pytest.raises(DmPolicyUnavailableError):
        await service.execute(SendDirectMessageCommand("lucia", "mateo", "hola", uuid4()))

    assert repository.saved == []


@pytest.mark.asyncio
async def test_rejects_empty_content_and_invalid_dm_policy() -> None:
    repository = FakeMessageRepository()
    service = _service(repository)

    with pytest.raises(InvalidMessageContentError):
        await service.execute(SendDirectMessageCommand("lucia", "mateo", "   ", uuid4()))
    with pytest.raises(InvalidRecipientError):
        await service.execute(SendDirectMessageCommand("lucia", "ab", "hola", uuid4()))

    assert repository.saved == []


@pytest.mark.asyncio
async def test_rejects_content_over_the_limit() -> None:
    repository = FakeMessageRepository()
    service = _service(repository, max_length=5)

    with pytest.raises(MessageTooLongError):
        await service.execute(SendDirectMessageCommand("lucia", "mateo", "123456", uuid4()))

    assert repository.saved == []
