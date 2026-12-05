from datetime import UTC, datetime
from uuid import uuid4

import pytest

from app.application.errors import (
    BlockedWordError,
    ChannelAccessDeniedError,
    ChannelNotFoundError,
    ChannelNotTextualError,
    InvalidMessageContentError,
    MentionDirectoryUnavailableError,
    MessageTooLongError,
    NonceConflictError,
)
from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_CHANNEL
from app.application.port.inbound.channel_messaging import SendChannelMessageCommand
from app.application.service.send_channel_message import SendChannelMessageService
from tests.support import (
    FakeChannelAccess,
    FakeMentionDirectory,
    FakeMessageRepository,
    RecordingPublisher,
    channel_access,
    mention_directory,
)


def _service(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
    publisher: RecordingPublisher,
    *,
    mention_targets: FakeMentionDirectory | None = None,
    max_length: int = 2000,
) -> SendChannelMessageService:
    return SendChannelMessageService(
        repository,
        access,
        mention_targets or FakeMentionDirectory(),
        publisher,
        max_length=max_length,
        clock=lambda: datetime(2026, 10, 9, 12, 0, tzinfo=UTC),
    )


@pytest.mark.asyncio
async def test_persists_and_publishes_a_valid_message() -> None:
    channel_id = uuid4()
    nonce = uuid4()
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository, FakeChannelAccess(channel_access(channel_id=channel_id)), publisher
    )

    message = await service.execute(SendChannelMessageCommand(channel_id, "lucia", "hola", nonce))

    assert message.seq == 1
    assert message.scope_id == channel_id
    assert message.author_username == "lucia"
    assert message.nonce == nonce
    assert repository.saved == [message]
    assert publisher.published == [message]


@pytest.mark.asyncio
async def test_does_not_persist_after_the_channel_was_purged() -> None:
    channel_id = uuid4()
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository, FakeChannelAccess(channel_access(channel_id=channel_id)), publisher
    )
    await repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id)

    with pytest.raises(ChannelNotFoundError):
        await service.execute(SendChannelMessageCommand(channel_id, "lucia", "tarde", uuid4()))

    assert repository.saved == []
    assert publisher.published == []


@pytest.mark.asyncio
@pytest.mark.parametrize("content", ["", " \t", "hola"])
async def test_sends_an_attachment_with_or_without_text(content: str) -> None:
    channel_id, upload_id = uuid4(), uuid4()
    repository, publisher = FakeMessageRepository(), RecordingPublisher()
    service = _service(
        repository, FakeChannelAccess(channel_access(channel_id=channel_id)), publisher
    )
    command = SendChannelMessageCommand(
        channel_id, "lucia", content, uuid4(), attachment_upload_id=upload_id
    )
    message = await service.execute(command)
    assert await service.execute(command) == message
    assert message.content == (content if content.strip() else "")
    assert message.attachment_upload_id == upload_id
    assert publisher.published == [message]


@pytest.mark.asyncio
async def test_rejects_empty_content() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    access = FakeChannelAccess(channel_access())
    service = _service(repository, access, publisher)

    with pytest.raises(InvalidMessageContentError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "   ", uuid4()))

    assert repository.saved == []
    assert publisher.published == []
    assert access.calls == []


@pytest.mark.asyncio
async def test_rejects_content_over_the_limit() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access())
    service = _service(repository, access, RecordingPublisher(), max_length=10)

    with pytest.raises(MessageTooLongError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "x" * 11, uuid4()))

    assert repository.saved == []
    assert access.calls == []


@pytest.mark.asyncio
async def test_rejects_voice_channels() -> None:
    repository = FakeMessageRepository()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(channel_type="VOICE")),
        RecordingPublisher(),
    )

    with pytest.raises(ChannelNotTextualError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "hola", uuid4()))

    assert repository.saved == []


@pytest.mark.asyncio
async def test_rejects_users_without_send_permission() -> None:
    repository = FakeMessageRepository()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(permissions=frozenset({"view_channels"}))),
        RecordingPublisher(),
    )

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "hola", uuid4()))

    assert repository.saved == []


@pytest.mark.asyncio
async def test_rejects_users_without_view_permission() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(permissions=frozenset({"send_messages"}))),
        publisher,
    )

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "hola", uuid4()))

    assert repository.saved == []
    assert publisher.published == []


@pytest.mark.asyncio
async def test_rejects_content_with_a_blocked_word() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(blocked_words=frozenset({"insulto", "spam"}))),
        publisher,
    )

    with pytest.raises(BlockedWordError):
        await service.execute(
            SendChannelMessageCommand(uuid4(), "lucia", "esto es un Insulto", uuid4())
        )

    assert repository.saved == []
    assert publisher.published == []


@pytest.mark.asyncio
async def test_rejects_content_with_a_leet_variant_of_a_blocked_word() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(blocked_words=frozenset({"hola"}))),
        publisher,
    )

    with pytest.raises(BlockedWordError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "h0l4", uuid4()))

    assert repository.saved == []
    assert publisher.published == []


@pytest.mark.asyncio
async def test_allows_content_that_only_contains_a_blocked_word_as_part_of_another() -> None:
    # Coincidencia por palabra completa: "culo" no bloquea "vínculo".
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(blocked_words=frozenset({"culo"}))),
        publisher,
    )

    message = await service.execute(
        SendChannelMessageCommand(uuid4(), "lucia", "esto es un vínculo", uuid4())
    )

    assert repository.saved == [message]


@pytest.mark.asyncio
async def test_allows_content_without_any_blocked_word() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(
        repository,
        FakeChannelAccess(channel_access(blocked_words=frozenset({"insulto"}))),
        publisher,
    )

    message = await service.execute(
        SendChannelMessageCommand(uuid4(), "lucia", "hola a todos", uuid4())
    )

    assert repository.saved == [message]
    assert publisher.published == [message]


@pytest.mark.asyncio
async def test_repeated_nonce_returns_the_existing_message_without_publishing_again() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(repository, FakeChannelAccess(channel_access()), publisher)
    command = SendChannelMessageCommand(uuid4(), "lucia", "hola", uuid4())

    first = await service.execute(command)
    second = await service.execute(command)

    assert first == second
    assert len(repository.saved) == 1
    assert publisher.published == [first]


@pytest.mark.asyncio
async def test_repeated_nonce_with_other_content_returns_the_original_message() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(repository, FakeChannelAccess(channel_access()), publisher)
    nonce = uuid4()
    channel_id = uuid4()

    first = await service.execute(SendChannelMessageCommand(channel_id, "lucia", "hola", nonce))
    second = await service.execute(
        SendChannelMessageCommand(channel_id, "lucia", "otro texto", nonce)
    )

    assert second == first
    assert len(repository.saved) == 1
    assert publisher.published == [first]


@pytest.mark.asyncio
async def test_reusing_a_nonce_in_another_channel_is_rejected() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    service = _service(repository, FakeChannelAccess(channel_access()), publisher)
    nonce = uuid4()

    first = await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "hola", nonce))

    with pytest.raises(NonceConflictError):
        await service.execute(SendChannelMessageCommand(uuid4(), "lucia", "hola", nonce))

    assert repository.saved == [first]
    assert publisher.published == [first]


@pytest.mark.asyncio
async def test_resolves_mentions_and_notifies_their_recipients() -> None:
    channel_id = uuid4()
    server_id = uuid4()
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    directory = FakeMentionDirectory(
        mention_directory(
            members={
                "lucia": (),
                "mateo": ("Moderador",),
                "nico": ("Moderador",),
            },
            roles=("Moderador",),
        )
    )
    service = _service(
        repository,
        FakeChannelAccess(channel_access(channel_id=channel_id, server_id=server_id)),
        publisher,
        mention_targets=directory,
    )

    message = await service.execute(
        SendChannelMessageCommand(channel_id, "lucia", "hola @mateo y @Moderador", uuid4())
    )

    assert message.mentions == (
        MentionToken(kind="user", target="mateo"),
        MentionToken(kind="role", target="Moderador"),
    )
    assert message.mention_recipients == ("mateo", "nico")
    assert publisher.mentions == [(message, ("mateo", "nico"), server_id)]
    assert directory.calls == [(channel_id, "lucia")]


@pytest.mark.asyncio
async def test_does_not_ask_for_the_directory_without_an_at_sign() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    directory = FakeMentionDirectory(mention_directory(members={"lucia": (), "mateo": ()}))
    service = _service(
        repository, FakeChannelAccess(channel_access()), publisher, mention_targets=directory
    )

    message = await service.execute(
        SendChannelMessageCommand(uuid4(), "lucia", "hola mateo", uuid4())
    )

    assert message.mentions == ()
    assert message.mention_recipients == ()
    assert publisher.mentions == []
    assert directory.calls == []


@pytest.mark.asyncio
async def test_sends_the_message_without_mentions_when_the_directory_is_unavailable() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    directory = FakeMentionDirectory(MentionDirectoryUnavailableError("sin servidor"))
    service = _service(
        repository, FakeChannelAccess(channel_access()), publisher, mention_targets=directory
    )

    message = await service.execute(
        SendChannelMessageCommand(uuid4(), "lucia", "hola @mateo", uuid4())
    )

    assert message.mentions == ()
    assert message.mention_recipients == ()
    assert publisher.published == [message]
    assert publisher.mentions == []


@pytest.mark.asyncio
async def test_treats_everyone_as_plain_text_without_the_permission() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    directory = FakeMentionDirectory(
        mention_directory(
            members={"lucia": (), "mateo": ()},
            can_mention_everyone=False,
        )
    )
    service = _service(
        repository, FakeChannelAccess(channel_access()), publisher, mention_targets=directory
    )

    message = await service.execute(
        SendChannelMessageCommand(uuid4(), "lucia", "hola @everyone", uuid4())
    )

    assert message.mentions == ()
    assert message.mention_recipients == ()
    assert publisher.mentions == []


@pytest.mark.asyncio
async def test_everyone_notifies_all_members_except_the_author() -> None:
    repository = FakeMessageRepository()
    publisher = RecordingPublisher()
    access = channel_access()
    directory = FakeMentionDirectory(
        mention_directory(
            members={"lucia": (), "mateo": (), "nico": ()},
            can_mention_everyone=True,
        )
    )
    service = _service(
        repository,
        FakeChannelAccess(access),
        publisher,
        mention_targets=directory,
    )

    message = await service.execute(
        SendChannelMessageCommand(access.channel_id, "lucia", "@everyone miren", uuid4())
    )

    assert message.mentions == (MentionToken(kind="everyone", target="everyone"),)
    assert message.mention_recipients == ("mateo", "nico")
    assert publisher.mentions == [(message, ("mateo", "nico"), access.server_id)]
