from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest

from app.application.errors import (
    ChannelAccessDeniedError,
    ChannelAccessUnavailableError,
    ChannelNotFoundError,
)
from app.application.model.channel_access import ChannelAccess
from app.application.port.inbound.channel_messaging import SubscribeChannelCommand
from app.application.service.subscribe_channel import SubscribeChannelService
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    channel_access,
    stored_message,
)


def _service(
    access: FakeChannelAccess,
    repository: FakeMessageRepository | None = None,
    *,
    resync_limit: int = 200,
) -> SubscribeChannelService:
    return SubscribeChannelService(
        access,
        repository or FakeMessageRepository(),
        resync_limit=resync_limit,
    )


@pytest.mark.asyncio
async def test_authorizes_subscription_with_view_permission() -> None:
    channel_id = uuid4()
    access = FakeChannelAccess(channel_access(channel_id=channel_id))
    service = _service(access)

    result = await service.execute(SubscribeChannelCommand(channel_id=channel_id, username="lucia"))

    assert result.access.channel_id == channel_id
    assert result.resynced is False
    assert result.delta == ()
    assert result.resync_required is False
    assert access.calls == [(channel_id, "lucia")]


@pytest.mark.asyncio
async def test_rejects_subscription_without_view_permission() -> None:
    service = _service(FakeChannelAccess(channel_access(permissions=frozenset({"send_messages"}))))

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(SubscribeChannelCommand(channel_id=uuid4(), username="lucia"))


@pytest.mark.asyncio
async def test_propagates_a_missing_channel() -> None:
    service = _service(FakeChannelAccess(ChannelNotFoundError("nope")))

    with pytest.raises(ChannelNotFoundError):
        await service.execute(SubscribeChannelCommand(channel_id=uuid4(), username="lucia"))


@pytest.mark.asyncio
async def test_propagates_an_unavailable_authorization_service() -> None:
    service = _service(FakeChannelAccess(ChannelAccessUnavailableError("down")))

    with pytest.raises(ChannelAccessUnavailableError):
        await service.execute(SubscribeChannelCommand(channel_id=uuid4(), username="lucia"))


@pytest.mark.asyncio
async def test_catch_up_returns_only_messages_after_the_cursor() -> None:
    channel_id = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=channel_id, content="previo"),
        stored_message(seq=2, channel_id=channel_id, content="perdido"),
        stored_message(
            seq=3,
            channel_id=channel_id,
            content="borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    service = _service(FakeChannelAccess(channel_access(channel_id=channel_id)), repository)

    result = await service.execute(
        SubscribeChannelCommand(channel_id=channel_id, username="lucia", after_seq=1)
    )

    assert result.resynced is True
    assert result.resync_required is False
    assert [message.content for message in result.delta] == ["perdido", "borrado"]
    assert result.delta[1].is_deleted is True


@pytest.mark.asyncio
async def test_catch_up_includes_an_edit_of_a_message_older_than_the_seq_cursor() -> None:
    channel_id = uuid4()
    repository = FakeMessageRepository()
    old = stored_message(seq=1, channel_id=channel_id, content="texto viejo")
    repository.seed(
        old,
        stored_message(seq=2, channel_id=channel_id, content="dos"),
        stored_message(seq=3, channel_id=channel_id, content="tres"),
    )
    edited = await repository.update_content(
        old.id,
        content="texto editado",
        edited_at=datetime.now(UTC),
    )
    assert edited is not None
    service = _service(FakeChannelAccess(channel_access(channel_id=channel_id)), repository)

    result = await service.execute(
        SubscribeChannelCommand(
            channel_id=channel_id,
            username="lucia",
            after_seq=3,
            after_change_seq=3,
        )
    )

    assert result.resynced is True
    assert [(message.id, message.content) for message in result.delta] == [
        (old.id, "texto editado")
    ]
    assert result.delta[0].change_seq == 4


@pytest.mark.asyncio
async def test_catch_up_includes_a_tombstone_older_than_the_seq_cursor() -> None:
    channel_id = uuid4()
    repository = FakeMessageRepository()
    old = stored_message(seq=1, channel_id=channel_id, content="se va")
    repository.seed(
        old,
        stored_message(seq=2, channel_id=channel_id, content="dos"),
        stored_message(seq=3, channel_id=channel_id, content="tres"),
    )
    deleted = await repository.mark_deleted(
        old.id,
        deleted_by="lucia",
        deleted_at=datetime.now(UTC),
    )
    assert deleted is not None
    service = _service(FakeChannelAccess(channel_access(channel_id=channel_id)), repository)

    result = await service.execute(
        SubscribeChannelCommand(
            channel_id=channel_id,
            username="lucia",
            after_seq=3,
            after_change_seq=3,
        )
    )

    assert result.resynced is True
    assert [message.id for message in result.delta] == [old.id]
    assert result.delta[0].is_deleted is True
    assert result.delta[0].change_seq == 4


@pytest.mark.asyncio
async def test_a_delta_over_the_limit_requires_a_rest_resync() -> None:
    channel_id = uuid4()
    repository = FakeMessageRepository()
    repository.seed(*(stored_message(seq=i, channel_id=channel_id) for i in range(1, 5)))
    service = _service(
        FakeChannelAccess(channel_access(channel_id=channel_id)),
        repository,
        resync_limit=2,
    )

    result = await service.execute(
        SubscribeChannelCommand(channel_id=channel_id, username="lucia", after_seq=0)
    )

    assert result.resync_required is True
    assert result.resynced is False
    assert result.delta == ()


class _ObservingRepository(FakeMessageRepository):
    def __init__(self) -> None:
        super().__init__()
        self.hook_ran = False
        self.hook_ran_before_delta = False

    async def list_by_scope(self, *args: object, **kwargs: object) -> list:
        self.hook_ran_before_delta = self.hook_ran
        return await super().list_by_scope(*args, **kwargs)  # type: ignore[arg-type]


@pytest.mark.asyncio
async def test_calls_on_authorized_before_resolving_the_delta() -> None:
    channel_id = uuid4()
    repository = _ObservingRepository()
    repository.seed(stored_message(seq=1, channel_id=channel_id))
    access = channel_access(channel_id=channel_id)
    service = _service(FakeChannelAccess(access), repository)
    received: list[ChannelAccess] = []

    async def on_authorized(granted: ChannelAccess) -> None:
        received.append(granted)
        repository.hook_ran = True

    result = await service.execute(
        SubscribeChannelCommand(channel_id=channel_id, username="lucia", after_seq=0),
        on_authorized=on_authorized,
    )

    assert repository.hook_ran_before_delta is True
    assert result.resynced is True
    # El acceso trae el servidor del canal, que el registro guarda junto a la suscripción.
    assert received == [access]


@pytest.mark.asyncio
async def test_does_not_call_on_authorized_when_authorization_fails() -> None:
    called = False
    service = _service(FakeChannelAccess(channel_access(permissions=frozenset())))

    async def on_authorized(_: ChannelAccess) -> None:
        nonlocal called
        called = True

    with pytest.raises(ChannelAccessDeniedError):
        await service.execute(
            SubscribeChannelCommand(channel_id=uuid4(), username="lucia"),
            on_authorized=on_authorized,
        )

    assert called is False
