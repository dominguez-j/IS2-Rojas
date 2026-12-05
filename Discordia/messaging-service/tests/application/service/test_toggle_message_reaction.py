from uuid import UUID

import pytest

from app.application.errors import ChannelAccessDeniedError, InvalidReactionError
from app.application.port.inbound.channel_messaging import ToggleMessageReactionCommand
from app.application.service.toggle_message_reaction import ToggleMessageReactionService
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    RecordingPublisher,
    channel_access,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")


def _fixture(
    permissions: frozenset[str] = frozenset({"view_channels", "add_reactions"}),
) -> tuple[ToggleMessageReactionService, FakeMessageRepository, RecordingPublisher]:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=7, channel_id=CHANNEL_ID))
    publisher = RecordingPublisher()
    service = ToggleMessageReactionService(
        repository,
        FakeChannelAccess(channel_access(channel_id=CHANNEL_ID, permissions=permissions)),
        publisher,
    )
    return service, repository, publisher


@pytest.mark.asyncio
async def test_toggles_and_publishes_the_current_reaction_summary() -> None:
    service, repository, publisher = _fixture()
    message = repository.saved[0]
    command = ToggleMessageReactionCommand(
        message_id=message.id,
        username="lucia",
        emoji="👍",
    )

    added = await service.execute(command)
    removed = await service.execute(command)

    assert added.usernames == ("lucia",)
    assert removed.usernames == ()
    assert added.message_seq == 7
    assert publisher.reactions == [added, removed]


@pytest.mark.asyncio
async def test_rejects_reactions_without_permission() -> None:
    service, repository, publisher = _fixture(frozenset({"view_channels"}))

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(
            ToggleMessageReactionCommand(
                message_id=repository.saved[0].id,
                username="lucia",
                emoji="🔥",
            )
        )

    assert publisher.reactions == []


@pytest.mark.asyncio
@pytest.mark.parametrize("emoji", ["", "   ", "x" * 33])
async def test_rejects_invalid_emoji(emoji: str) -> None:
    service, repository, _ = _fixture()

    with pytest.raises(InvalidReactionError):
        await service.execute(
            ToggleMessageReactionCommand(
                message_id=repository.saved[0].id,
                username="lucia",
                emoji=emoji,
            )
        )
