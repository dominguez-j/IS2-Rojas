from unittest.mock import AsyncMock, Mock
from uuid import uuid4

from app.adapter.inbound.messaging.channel_push import (
    AUTH_CHANGED,
    AuthorizationChanged,
    ChannelPushRuntime,
)
from app.application.model.chat_push import ChannelMessagePush
from app.application.service.channel_push import ChannelPush
from app.application.service.durable_channel_push import DurableChannelPush


async def test_page_with_no_readers_continues_and_invalidated_snapshot_never_sends():
    state, bus, delivery = AsyncMock(), AsyncMock(), AsyncMock()
    event = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "author", "preview")
    state.version.return_value = "old"
    state.current_audience.return_value = ("old", "old", None)
    state.enqueue.return_value = 1
    service = ChannelPush(state, bus, delivery)
    await service.message(event)
    first_id = bus.readers.await_args.args[0]
    pending = state.remember.await_args.args[1]
    state.claim.return_value = pending
    await service.readers(first_id, event.server_id, event.channel_id, [], "cursor")
    assert bus.readers.await_args.args[-1] == "cursor"
    delivery.execute_channel.assert_not_awaited()
    second_id = bus.readers.await_args.args[0]
    state.claim.return_value = state.remember.await_args.args[1]
    state.version.return_value = "new"
    await service.readers(second_id, event.server_id, event.channel_id, ["reader"], None)
    delivery.execute_channel.assert_not_awaited()
    state.complete.assert_not_awaited()


async def test_cached_audience_and_concurrent_cache_misses():
    state, bus, delivery = AsyncMock(), AsyncMock(), AsyncMock()
    event = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "author", "preview")
    service = ChannelPush(state, bus, delivery)
    state.version.return_value = "v1"
    state.current_audience.return_value = ("v1", "v1", ["reader"])
    await service.message(event)
    delivery.execute_channel.assert_awaited_once_with(event, ["reader"])
    bus.readers.assert_not_awaited()
    state.current_audience.return_value = ("v1", "v1", None)
    state.enqueue.side_effect = [1, 0]
    await service.message(event)
    await service.message(event)
    bus.readers.assert_awaited_once()


async def test_failed_second_page_discards_partial_audience():
    state, bus, delivery = AsyncMock(), AsyncMock(), AsyncMock()
    event = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "author", "preview")
    state.version.return_value = "v1"
    state.current_audience.return_value = ("v1", "v1", None)
    state.enqueue.return_value = 1
    service = ChannelPush(state, bus, delivery)
    await service.message(event)
    state.claim.return_value = state.remember.await_args.args[1]
    await service.readers(
        bus.readers.await_args.args[0], event.server_id, event.channel_id, ["reader"], "cursor"
    )
    pending = state.remember.await_args.args[1]
    state.claim.return_value = pending
    await service.readers(
        bus.readers.await_args.args[0], event.server_id, event.channel_id, None, None
    )
    state.discard.assert_awaited_once_with(pending)
    state.complete.assert_not_awaited()
    delivery.execute_channel.assert_not_awaited()


async def test_reader_only_invalidation_does_not_wake_binding_reconciliation():
    state = AsyncMock()
    durable = DurableChannelPush(state, AsyncMock(), AsyncMock())
    wake_bindings = Mock()
    runtime = ChannelPushRuntime(
        durable, durable, AsyncMock(), AsyncMock(), "test", bindings_changed=wake_bindings
    )
    base = dict(
        type="server.authorization.changed",
        version=1,
        serverId=uuid4(),
        channelIds=[uuid4()],
        usernames=["ana"],
    )
    role = AuthorizationChanged(**base, eventId=uuid4(), reason="role_assigned")
    await runtime.control(AUTH_CHANGED, role.model_dump_json().encode())
    assert state.apply_authorization_change.await_args.args[0].membership_users == ()
    wake_bindings.assert_not_called()

    joined = AuthorizationChanged(**base, eventId=uuid4(), reason="member_joined")
    await runtime.control(AUTH_CHANGED, joined.model_dump_json().encode())
    assert state.apply_authorization_change.await_args.args[0].membership_users == ("ana",)
    wake_bindings.assert_called_once_with()
