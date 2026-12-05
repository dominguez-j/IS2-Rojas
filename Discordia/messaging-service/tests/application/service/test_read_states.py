from datetime import UTC, datetime
from uuid import UUID

import pytest

from app.application.errors import (
    ChannelAccessDeniedError,
    ChannelAccessUnavailableError,
    InvalidReadStateError,
)
from app.application.model.mentions import MentionToken
from app.application.model.read_state import ChannelReadState, VisibleChannel
from app.application.port.inbound.channel_messaging import (
    MarkChannelReadCommand,
    MarkServerReadCommand,
)
from app.application.service.read_states import (
    ListReadStatesService,
    ListWatchedChannelsService,
    MarkChannelReadService,
    MarkServerReadService,
)
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    FakeReadStateRepository,
    channel_access,
    stored_message,
)

SERVER_ID = UUID("00000000-0000-0000-0000-000000000300")
GENERAL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
MEMES_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f61")
QUIET_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f62")
OTHER_SERVER_ID = UUID("00000000-0000-0000-0000-000000000301")
OTHER_SERVER_CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f63")


def _visible(*channel_ids: UUID) -> list[VisibleChannel]:
    return [
        VisibleChannel(channel_id=channel_id, server_id=SERVER_ID) for channel_id in channel_ids
    ]


@pytest.mark.asyncio
async def test_lists_unread_only_where_another_author_wrote_after_the_read_position() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=GENERAL_ID, author="mateo"),
        stored_message(seq=2, channel_id=MEMES_ID, author="mateo"),
        stored_message(seq=3, channel_id=MEMES_ID, author="lucia"),
        stored_message(seq=4, channel_id=GENERAL_ID, author="lucia"),
    )
    read_states = FakeReadStateRepository()
    await read_states.advance("lucia", GENERAL_ID, 1)
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID, MEMES_ID, QUIET_ID))

    states = await ListReadStatesService(access, repository, read_states).execute("lucia")

    assert states == [
        ChannelReadState(channel_id=GENERAL_ID, server_id=SERVER_ID, last_seq=1, last_read_seq=1),
        ChannelReadState(channel_id=MEMES_ID, server_id=SERVER_ID, last_seq=2, last_read_seq=0),
        ChannelReadState(channel_id=QUIET_ID, server_id=SERVER_ID, last_seq=0, last_read_seq=0),
    ]
    assert [state.has_unread for state in states] == [False, True, False]


@pytest.mark.asyncio
async def test_deleted_messages_do_not_count_as_unread() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=GENERAL_ID, author="mateo", deleted_at=datetime.now(UTC))
    )
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    states = await ListReadStatesService(access, repository, FakeReadStateRepository()).execute(
        "lucia"
    )

    assert states[0].has_unread is False


@pytest.mark.asyncio
async def test_lists_nothing_when_the_user_sees_no_channels() -> None:
    access = FakeChannelAccess(channel_access(), visible=[])

    states = await ListReadStatesService(
        access, FakeMessageRepository(), FakeReadStateRepository()
    ).execute("lucia")

    assert states == []


@pytest.mark.asyncio
async def test_marks_the_channel_read_up_to_the_requested_message() -> None:
    repository = FakeMessageRepository()
    repository.seed(*(stored_message(seq=seq, channel_id=GENERAL_ID) for seq in (1, 2, 3)))
    read_states = FakeReadStateRepository()
    service = MarkChannelReadService(
        FakeChannelAccess(channel_access(channel_id=GENERAL_ID)), repository, read_states
    )

    await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", 2))

    assert read_states.positions == {("lucia", GENERAL_ID): 2}


@pytest.mark.asyncio
async def test_caps_the_read_position_at_the_last_message_of_the_channel() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=3, channel_id=GENERAL_ID))
    read_states = FakeReadStateRepository()
    service = MarkChannelReadService(
        FakeChannelAccess(channel_access(channel_id=GENERAL_ID)), repository, read_states
    )

    await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", 999))

    assert read_states.positions == {("lucia", GENERAL_ID): 3}


@pytest.mark.asyncio
async def test_never_moves_the_read_position_backwards() -> None:
    repository = FakeMessageRepository()
    repository.seed(*(stored_message(seq=seq, channel_id=GENERAL_ID) for seq in (1, 2, 3)))
    read_states = FakeReadStateRepository()
    service = MarkChannelReadService(
        FakeChannelAccess(channel_access(channel_id=GENERAL_ID)), repository, read_states
    )

    await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", 3))
    await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", 1))

    assert read_states.positions == {("lucia", GENERAL_ID): 3}


@pytest.mark.asyncio
async def test_rejects_marking_a_channel_the_user_cannot_view() -> None:
    read_states = FakeReadStateRepository()
    service = MarkChannelReadService(
        FakeChannelAccess(channel_access(channel_id=GENERAL_ID, permissions=frozenset())),
        FakeMessageRepository(),
        read_states,
    )

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", 1))
    assert read_states.positions == {}


@pytest.mark.asyncio
async def test_rejects_a_negative_read_position_without_authorizing() -> None:
    access = FakeChannelAccess(channel_access(channel_id=GENERAL_ID))
    service = MarkChannelReadService(access, FakeMessageRepository(), FakeReadStateRepository())

    with pytest.raises(InvalidReadStateError):
        await service.execute(MarkChannelReadCommand(GENERAL_ID, "lucia", -1))
    assert access.calls == []


@pytest.mark.asyncio
async def test_marks_every_visible_channel_of_the_server_read_up_to_its_last_message() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=4, channel_id=GENERAL_ID, author="mateo"),
        stored_message(seq=2, channel_id=MEMES_ID, author="lucia"),
        stored_message(seq=6, channel_id=OTHER_SERVER_CHANNEL_ID, author="mateo"),
    )
    read_states = FakeReadStateRepository()
    access = FakeChannelAccess(
        channel_access(),
        visible=[
            *_visible(GENERAL_ID, MEMES_ID, QUIET_ID),
            VisibleChannel(channel_id=OTHER_SERVER_CHANNEL_ID, server_id=OTHER_SERVER_ID),
        ],
    )

    await MarkServerReadService(access, repository, read_states).execute(
        MarkServerReadCommand(SERVER_ID, "lucia")
    )

    assert read_states.positions == {("lucia", GENERAL_ID): 4, ("lucia", MEMES_ID): 2}
    states = await ListReadStatesService(access, repository, read_states).execute("lucia")
    assert [state.has_unread for state in states] == [False, False, False, True]


@pytest.mark.asyncio
async def test_marking_a_server_never_moves_a_read_position_backwards() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=3, channel_id=GENERAL_ID, author="mateo"))
    read_states = FakeReadStateRepository()
    read_states.positions[("lucia", GENERAL_ID)] = 3
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    await MarkServerReadService(access, repository, read_states).execute(
        MarkServerReadCommand(SERVER_ID, "lucia")
    )

    assert read_states.positions == {("lucia", GENERAL_ID): 3}


@pytest.mark.asyncio
async def test_marking_a_server_without_visible_channels_marks_nothing() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=1, channel_id=GENERAL_ID, author="mateo"))
    read_states = FakeReadStateRepository()
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    await MarkServerReadService(access, repository, read_states).execute(
        MarkServerReadCommand(OTHER_SERVER_ID, "lucia")
    )

    assert read_states.positions == {}


@pytest.mark.asyncio
async def test_watched_channels_are_the_visible_channels() -> None:
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    assert await ListWatchedChannelsService(access).execute("lucia") == _visible(GENERAL_ID)


@pytest.mark.asyncio
async def test_watched_channels_propagate_an_unavailable_server_service() -> None:
    access = FakeChannelAccess(
        channel_access(), visible=ChannelAccessUnavailableError("sin server-service")
    )

    with pytest.raises(ChannelAccessUnavailableError):
        await ListWatchedChannelsService(access).execute("lucia")


@pytest.mark.asyncio
async def test_reports_a_channel_with_an_unread_mention() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=5,
            channel_id=GENERAL_ID,
            author="mateo",
            mentions=(MentionToken(kind="user", target="lucia"),),
            mention_recipients=("lucia",),
        )
    )
    read_states = FakeReadStateRepository()
    await read_states.advance("lucia", GENERAL_ID, 4)
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    states = await ListReadStatesService(access, repository, read_states).execute("lucia")

    assert states[0].has_mention is True


@pytest.mark.asyncio
async def test_does_not_report_a_mention_already_read() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=5,
            channel_id=GENERAL_ID,
            author="mateo",
            mentions=(MentionToken(kind="user", target="lucia"),),
            mention_recipients=("lucia",),
        )
    )
    read_states = FakeReadStateRepository()
    await read_states.advance("lucia", GENERAL_ID, 5)
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    states = await ListReadStatesService(access, repository, read_states).execute("lucia")

    assert states[0].has_mention is False


@pytest.mark.asyncio
async def test_does_not_report_a_mention_of_a_deleted_message() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=5,
            channel_id=GENERAL_ID,
            author="mateo",
            deleted_at=datetime.now(UTC),
            mentions=(MentionToken(kind="user", target="lucia"),),
            mention_recipients=("lucia",),
        )
    )
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    states = await ListReadStatesService(access, repository, FakeReadStateRepository()).execute(
        "lucia"
    )

    assert states[0].has_mention is False


@pytest.mark.asyncio
async def test_counts_each_unread_mention_message_per_channel() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=1,
            channel_id=GENERAL_ID,
            author="mateo",
            mentions=(MentionToken(kind="user", target="lucia"),),
            mention_recipients=("lucia",),
        ),
        stored_message(
            seq=2,
            channel_id=GENERAL_ID,
            author="nico",
            mentions=(MentionToken(kind="role", target="Moderador"),),
            mention_recipients=("lucia",),
        ),
        stored_message(
            seq=3,
            channel_id=MEMES_ID,
            author="mateo",
            mentions=(MentionToken(kind="everyone", target="everyone"),),
            mention_recipients=("lucia",),
        ),
    )
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID, MEMES_ID))

    states = await ListReadStatesService(access, repository, FakeReadStateRepository()).execute(
        "lucia"
    )

    assert [(state.channel_id, state.mention_count) for state in states] == [
        (GENERAL_ID, 2),
        (MEMES_ID, 1),
    ]
