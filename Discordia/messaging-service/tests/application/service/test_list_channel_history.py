from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest

from app.application.errors import (
    ChannelAccessDeniedError,
    ChannelNotFoundError,
    InvalidHistoryQueryError,
)
from app.application.port.inbound.channel_messaging import ListChannelHistoryCommand
from app.application.service.list_channel_history import ListChannelHistoryService
from tests.support import FakeChannelAccess, FakeMessageRepository, channel_access, stored_message

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")


def _service(
    repository: FakeMessageRepository,
    access: FakeChannelAccess | None = None,
    *,
    default_limit: int = 50,
    max_limit: int = 100,
) -> ListChannelHistoryService:
    return ListChannelHistoryService(
        repository,
        access or FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)),
        default_limit=default_limit,
        max_limit=max_limit,
    )


def _repository(*, count: int = 5) -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(
        *(stored_message(seq=seq, channel_id=CHANNEL_ID) for seq in range(1, count + 1))
    )
    return repository


def _command(**overrides: object) -> ListChannelHistoryCommand:
    values: dict[str, object] = {"channel_id": CHANNEL_ID, "username": "lucia"}
    values.update(overrides)
    return ListChannelHistoryCommand(**values)


@pytest.mark.asyncio
async def test_without_cursors_returns_the_latest_messages_ascending() -> None:
    service = _service(_repository(), default_limit=2)

    page = await service.execute(_command())

    assert [message.seq for message in page.items] == [4, 5]
    assert page.next_before == 4
    assert page.next_after == 5


@pytest.mark.asyncio
async def test_before_cursor_pages_backwards() -> None:
    service = _service(_repository())

    page = await service.execute(_command(before=5, limit=2))

    assert [message.seq for message in page.items] == [3, 4]
    assert page.next_before == 3
    assert page.next_after == 4


@pytest.mark.asyncio
async def test_after_cursor_pages_forward() -> None:
    service = _service(_repository())

    page = await service.execute(_command(after=2, limit=10))

    assert [message.seq for message in page.items] == [3, 4, 5]
    assert page.next_before == 3
    assert page.next_after == 5


@pytest.mark.asyncio
async def test_an_empty_result_has_no_cursors() -> None:
    service = _service(FakeMessageRepository())

    page = await service.execute(_command())

    assert page.items == ()
    assert page.next_before is None
    assert page.next_after is None


@pytest.mark.asyncio
async def test_deleted_messages_are_excluded_from_the_history() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, content="visible"),
        stored_message(
            seq=2,
            channel_id=CHANNEL_ID,
            content="borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    service = _service(repository)

    page = await service.execute(_command())

    assert [message.content for message in page.items] == ["visible"]


@pytest.mark.asyncio
async def test_rejects_history_without_view_permission() -> None:
    service = _service(
        _repository(),
        FakeChannelAccess(channel_access(permissions=frozenset({"send_messages"}))),
    )

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(_command())


@pytest.mark.asyncio
async def test_propagates_a_missing_channel() -> None:
    service = _service(_repository(), FakeChannelAccess(ChannelNotFoundError("nope")))

    with pytest.raises(ChannelNotFoundError):
        await service.execute(_command())


@pytest.mark.asyncio
async def test_rejects_combining_before_and_after() -> None:
    service = _service(_repository())

    with pytest.raises(InvalidHistoryQueryError):
        await service.execute(_command(before=5, after=1))


@pytest.mark.asyncio
@pytest.mark.parametrize(
    "overrides",
    [
        {"limit": 0},
        {"limit": 101},
        {"before": 0},
        {"after": -1},
    ],
)
async def test_rejects_invalid_cursors_and_limits(overrides: dict[str, object]) -> None:
    service = _service(_repository())

    with pytest.raises(InvalidHistoryQueryError):
        await service.execute(_command(**overrides))


@pytest.mark.asyncio
async def test_a_channel_without_other_messages_returns_an_empty_page() -> None:
    service = _service(_repository())

    page = await service.execute(_command(after=5))

    assert page.items == ()
    assert page.next_before is None
    assert page.next_after is None


@pytest.mark.asyncio
async def test_history_uses_the_username_from_the_command() -> None:
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    service = _service(_repository(), access)

    await service.execute(_command(username="mateo"))

    assert access.calls == [(CHANNEL_ID, "mateo")]


@pytest.mark.asyncio
async def test_other_channels_are_not_mixed_in() -> None:
    repository = _repository()
    repository.seed(stored_message(seq=6, channel_id=uuid4(), content="otro canal"))
    service = _service(repository)

    page = await service.execute(_command())

    assert [message.content for message in page.items] == ["hola"] * 5
