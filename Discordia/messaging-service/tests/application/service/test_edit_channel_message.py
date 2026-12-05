from dataclasses import replace
from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest

from app.application.errors import (
    BlockedWordError,
    ChannelAccessDeniedError,
    InvalidMessageContentError,
    MentionDirectoryUnavailableError,
    MessageNotFoundError,
    MessageTooLongError,
)
from app.application.model.mentions import MentionToken
from app.application.port.inbound.channel_messaging import EditChannelMessageCommand
from app.application.service.edit_channel_message import EditChannelMessageService
from tests.support import (
    FakeChannelAccess,
    FakeMentionDirectory,
    FakeMessageRepository,
    RecordingPublisher,
    channel_access,
    mention_directory,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
FIXED_NOW = datetime(2026, 10, 19, 12, 0, tzinfo=UTC)


async def test_edit_can_remove_all_text_when_an_attachment_remains() -> None:
    repository = FakeMessageRepository()
    upload_id = uuid4()
    message = replace(
        stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", content="hola"),
        attachment_upload_id=upload_id,
    )
    repository.seed(message)
    publisher = RecordingPublisher()
    service = _service(repository, publisher)
    command = EditChannelMessageCommand(message_id=message.id, username="lucia", content=" \t")
    edited = await service.execute(command)
    assert await service.execute(command) == edited
    assert edited.content == ""
    assert edited.attachment_upload_id == upload_id
    assert publisher.updated == [edited]


async def test_muted_author_cannot_publish_by_editing_an_old_message() -> None:
    # El silencio revoca `send_messages`: editar es publicar contenido nuevo.
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    muted = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID, permissions=frozenset({"view_channels"}))
    )
    service = _service(repository, publisher, muted)

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(
            EditChannelMessageCommand(message_id=message.id, username="lucia", content="spam")
        )

    assert repository.saved[0].content == "hola"
    assert publisher.updated == []


async def test_edit_cannot_dodge_the_blocked_words_filter() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    filtered = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID, blocked_words=frozenset({"tonto"}))
    )
    service = _service(repository, publisher, filtered)

    for content in ("sos un tonto", "sos un t0nt0"):
        with pytest.raises(BlockedWordError):
            await service.execute(
                EditChannelMessageCommand(message_id=message.id, username="lucia", content=content)
            )

    assert repository.saved[0].content == "hola"
    assert publisher.updated == []


async def test_saving_the_same_content_stays_harmless_for_a_muted_author() -> None:
    # Sin cambios no se publica nada, así que no hace falta `send_messages`.
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    muted = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID, permissions=frozenset({"view_channels"}))
    )
    service = _service(repository, publisher, muted)

    result = await service.execute(
        EditChannelMessageCommand(message_id=message.id, username="lucia", content="hola")
    )

    assert result == message
    assert publisher.updated == []


def _repository() -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", content="hola"))
    return repository


def _service(
    repository: FakeMessageRepository,
    publisher: RecordingPublisher | None = None,
    access: FakeChannelAccess | None = None,
    *,
    mention_targets: FakeMentionDirectory | None = None,
    max_length: int = 2000,
) -> EditChannelMessageService:
    return EditChannelMessageService(
        repository,
        access or FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)),
        mention_targets or FakeMentionDirectory(),
        publisher or RecordingPublisher(),
        max_length=max_length,
        clock=lambda: FIXED_NOW,
    )


@pytest.mark.asyncio
async def test_author_edits_the_content_and_it_is_published() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()

    edited = await _service(repository, publisher).execute(
        EditChannelMessageCommand(message_id=message.id, username="lucia", content="hola, che")
    )

    assert edited.content == "hola, che"
    assert edited.edited_at == FIXED_NOW
    assert edited.seq == message.seq
    assert repository.saved[0] == edited
    assert publisher.updated == [edited]


@pytest.mark.asyncio
async def test_author_without_view_channels_cannot_edit() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"send_messages"}),
        )
    )

    with pytest.raises(ChannelAccessDeniedError):
        await _service(repository, publisher, access).execute(
            EditChannelMessageCommand(message_id=message.id, username="lucia", content="trucho")
        )

    assert repository.saved[0].content == "hola"
    assert publisher.updated == []
    assert access.calls == [(CHANNEL_ID, "lucia")]


@pytest.mark.asyncio
async def test_someone_else_cannot_edit_even_with_manage_messages() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()

    with pytest.raises(ChannelAccessDeniedError):
        await _service(repository, publisher).execute(
            EditChannelMessageCommand(message_id=message.id, username="mateo", content="trucho")
        )

    assert repository.saved[0].content == "hola"
    assert publisher.updated == []


@pytest.mark.asyncio
@pytest.mark.parametrize("content", ["", "   "])
async def test_rejects_empty_content(content: str) -> None:
    repository = _repository()

    with pytest.raises(InvalidMessageContentError):
        await _service(repository).execute(
            EditChannelMessageCommand(
                message_id=repository.saved[0].id, username="lucia", content=content
            )
        )


@pytest.mark.asyncio
async def test_rejects_content_over_the_limit() -> None:
    repository = _repository()

    with pytest.raises(MessageTooLongError):
        await _service(repository, max_length=5).execute(
            EditChannelMessageCommand(
                message_id=repository.saved[0].id, username="lucia", content="demasiado"
            )
        )


@pytest.mark.asyncio
async def test_unknown_message_raises_not_found() -> None:
    with pytest.raises(MessageNotFoundError):
        await _service(FakeMessageRepository()).execute(
            EditChannelMessageCommand(message_id=uuid4(), username="lucia", content="hola")
        )


@pytest.mark.asyncio
async def test_deleted_message_cannot_be_edited() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", deleted_at=FIXED_NOW)
    )

    with pytest.raises(MessageNotFoundError):
        await _service(repository).execute(
            EditChannelMessageCommand(
                message_id=repository.saved[0].id, username="lucia", content="revivido"
            )
        )


@pytest.mark.asyncio
async def test_same_content_is_a_no_op_and_does_not_republish() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()

    result = await _service(repository, publisher).execute(
        EditChannelMessageCommand(message_id=message.id, username="lucia", content="hola")
    )

    assert result == message
    assert result.edited_at is None
    assert publisher.updated == []


@pytest.mark.asyncio
async def test_edit_updates_mentions_without_notifying_again() -> None:
    repository = _repository()
    message = repository.saved[0]
    publisher = RecordingPublisher()
    directory = FakeMentionDirectory(
        mention_directory(
            members={"lucia": (), "mateo": ("Moderador",)},
            roles=("Moderador",),
        )
    )

    edited = await _service(repository, publisher, mention_targets=directory).execute(
        EditChannelMessageCommand(message_id=message.id, username="lucia", content="hola @mateo")
    )

    assert edited.mentions == (MentionToken(kind="user", target="mateo"),)
    assert edited.mention_recipients == ("mateo",)
    assert repository.saved[0].mentions == edited.mentions
    assert publisher.updated == [edited]
    assert publisher.mentions == []


@pytest.mark.asyncio
async def test_edit_clears_the_mentions_when_the_new_content_has_none() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=1,
            channel_id=CHANNEL_ID,
            content="hola @mateo",
            mentions=(MentionToken(kind="user", target="mateo"),),
            mention_recipients=("mateo",),
        )
    )
    message = repository.saved[0]

    edited = await _service(repository).execute(
        EditChannelMessageCommand(
            message_id=message.id, username="lucia", content="hola sin menciones"
        )
    )

    assert edited.mentions == ()
    assert edited.mention_recipients == ()
    assert repository.saved[0].mentions == ()


@pytest.mark.asyncio
async def test_edit_clears_mentions_when_the_directory_is_unavailable() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=1,
            channel_id=CHANNEL_ID,
            content="hola @mateo",
            mentions=(MentionToken(kind="user", target="mateo"),),
            mention_recipients=("mateo",),
        )
    )
    message = repository.saved[0]
    directory = FakeMentionDirectory(MentionDirectoryUnavailableError("sin servidor"))

    edited = await _service(repository, mention_targets=directory).execute(
        EditChannelMessageCommand(message_id=message.id, username="lucia", content="hola @nico")
    )

    assert edited.mentions == ()
    assert edited.mention_recipients == ()
    assert repository.saved[0].content == "hola @nico"
