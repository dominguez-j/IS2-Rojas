from datetime import UTC, datetime
from uuid import UUID

import pytest

from app.application.errors import InvalidSearchQueryError
from app.application.model.read_state import VisibleChannel
from app.application.port.inbound.channel_messaging import SearchChannelMessagesCommand
from app.application.service.search_channel_messages import SearchChannelMessagesService
from tests.support import FakeChannelAccess, FakeMessageRepository, channel_access, stored_message

SERVER_ID = UUID("00000000-0000-0000-0000-000000000300")
GENERAL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
MEMES_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f61")
OTHER_SERVER_ID = UUID("00000000-0000-0000-0000-000000000301")
OTHER_CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f62")


def _visible(*channel_ids: UUID) -> list[VisibleChannel]:
    return [
        VisibleChannel(channel_id=channel_id, server_id=SERVER_ID) for channel_id in channel_ids
    ]


def _service(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
    *,
    default_limit: int = 20,
    max_limit: int = 50,
) -> SearchChannelMessagesService:
    return SearchChannelMessagesService(
        repository,
        access,
        default_limit=default_limit,
        max_limit=max_limit,
    )


def _command(**overrides: object) -> SearchChannelMessagesCommand:
    values: dict[str, object] = {
        "server_id": SERVER_ID,
        "username": "lucia",
        "query": "hola",
    }
    values.update(overrides)
    return SearchChannelMessagesCommand(**values)


def _repository() -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=GENERAL_ID, author="mateo", content="Hola mundo"),
        stored_message(seq=2, channel_id=MEMES_ID, author="lucia", content="hola desde memes"),
        stored_message(seq=3, channel_id=GENERAL_ID, author="mateo", content="otra cosa"),
        stored_message(seq=4, channel_id=OTHER_CHANNEL_ID, author="mateo", content="hola ajeno"),
    )
    return repository


@pytest.mark.asyncio
async def test_searches_only_visible_channels_of_the_requested_server() -> None:
    access = FakeChannelAccess(
        channel_access(),
        visible=[
            *_visible(GENERAL_ID, MEMES_ID),
            VisibleChannel(OTHER_CHANNEL_ID, OTHER_SERVER_ID),
        ],
    )

    page = await _service(_repository(), access).execute(_command())

    assert [message.seq for message in page.items] == [2, 1]
    assert page.total == 2
    assert {message.scope_id for message in page.items} == {GENERAL_ID, MEMES_ID}
    assert access.visible_calls == ["lucia"]


@pytest.mark.asyncio
async def test_author_filter_is_exact_and_combines_with_text() -> None:
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID, MEMES_ID))

    page = await _service(_repository(), access).execute(_command(author="mateo"))

    assert [message.seq for message in page.items] == [1]
    assert page.total == 1


@pytest.mark.asyncio
async def test_author_only_search_returns_recent_messages() -> None:
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID, MEMES_ID))

    page = await _service(_repository(), access).execute(_command(query=None, author="@mateo"))

    assert [message.seq for message in page.items] == [3, 1]
    assert page.total == 2


@pytest.mark.asyncio
async def test_deleted_messages_are_excluded() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=1,
            channel_id=GENERAL_ID,
            content="hola borrado",
            deleted_at=datetime.now(UTC),
        )
    )
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    page = await _service(repository, access).execute(_command())

    assert page.items == ()
    assert page.total == 0


@pytest.mark.asyncio
async def test_default_limit_and_offset_are_applied() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        *(
            stored_message(seq=seq, channel_id=GENERAL_ID, content=f"hola {seq}")
            for seq in range(1, 6)
        )
    )
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    page = await _service(repository, access, default_limit=2).execute(_command(offset=1))

    assert [message.seq for message in page.items] == [4, 3]
    assert page.total == 5


@pytest.mark.asyncio
async def test_a_user_without_visible_channels_gets_no_results() -> None:
    access = FakeChannelAccess(channel_access(), visible=[])

    page = await _service(_repository(), access).execute(_command())

    assert page.items == ()
    assert page.total == 0
    assert access.visible_calls == ["lucia"]


@pytest.mark.asyncio
@pytest.mark.parametrize(
    "overrides",
    [
        {"query": "   ", "author": None},
        {"query": None, "author": "@"},
        {"query": "x" * 201},
        {"author": "x" * 23},
        {"author": "dos palabras"},
        {"limit": 0},
        {"limit": 51},
        {"offset": -1},
    ],
)
async def test_rejects_invalid_search_parameters(overrides: dict[str, object]) -> None:
    access = FakeChannelAccess(channel_access(), visible=_visible(GENERAL_ID))

    with pytest.raises(InvalidSearchQueryError):
        await _service(_repository(), access).execute(_command(**overrides))

    assert access.visible_calls == []
