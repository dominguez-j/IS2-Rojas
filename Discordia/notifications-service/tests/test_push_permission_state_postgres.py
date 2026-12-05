import asyncio
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from sqlalchemy import text

from app.adapter.outbound.persistence.push_permission_state import SqlAlchemyPushPermissionState
from app.application.model.chat_push import ChannelMessagePush
from app.application.port.outbound.push_permission_state import (
    AuthorizationChange,
    PermissionScope,
    PermissionStateUnavailable,
)
from app.application.service.durable_channel_push import DurableChannelPush


async def test_concurrent_admission_pagination_and_retry(postgres_sessions):
    now = datetime.now(UTC)
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", clock=lambda: now)
    replica = SqlAlchemyPushPermissionState(postgres_sessions, "test", clock=lambda: now)
    server, channel = uuid4(), uuid4()
    scope = PermissionScope.channel(server, channel)
    first = ChannelMessagePush(uuid4(), server, channel, "author", "first")
    second = ChannelMessagePush(uuid4(), server, channel, "author", "second")
    one, two = await asyncio.gather(state.admit(scope, first), replica.admit(scope, second))
    assert (one.request is None) != (two.request is None)
    pending_request = one.request or two.request
    owner = first if one.request else second
    assert pending_request is not None
    assert (await replica.admit(scope, owner)).request == pending_request
    await replica.published(pending_request)
    assert (await state.admit(scope, owner)).request is None

    page = await state.resolve(scope, pending_request.request_id, ["ana"], "cursor", 5)
    assert page.request is not None
    assert await replica.current(scope) is None
    replay = await replica.resolve(scope, pending_request.request_id, ["ana"], "cursor", 5)
    assert replay.request == page.request
    result = await replica.resolve(scope, page.request.request_id, ["ana", "bea"], revision=5)
    assert result.snapshot == ("ana", "bea")
    assert {event.message_id for event in result.pending} == {first.message_id, second.message_id}
    await replica.delivered(scope, pending_request.request_id, first.message_id)
    assert (await state.resolve(scope, page.request.request_id, ["bea"], revision=5)).pending
    await replica.delivered(scope, page.request.request_id, first.message_id)
    replay = await state.resolve(scope, page.request.request_id, ["bea"], revision=5)
    assert replay.pending == (second,)
    now += timedelta(hours=6)
    assert await state.current(scope) is None


async def test_invalidated_or_mismatched_response_cannot_reopen_audience(postgres_sessions):
    now = datetime.now(UTC)
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", clock=lambda: now)
    server, channel = uuid4(), uuid4()
    scope = PermissionScope.channel(server, channel)
    event = ChannelMessagePush(uuid4(), server, channel, "author", "sample")
    first = (await state.admit(scope, event)).request
    assert first is not None
    await state.apply_authorization_change(AuthorizationChange(uuid4(), server, (), ("ana",)))
    assert (await state.resolve(scope, first.request_id, ["old"])).snapshot is None
    second = (await state.admit(scope, event)).request
    assert second is not None and second.request_id != first.request_id
    other = PermissionScope.channel(server, uuid4())
    assert (await state.resolve(other, second.request_id, ["wrong"])).snapshot is None
    page = await state.resolve(scope, second.request_id, ["ana"], "page", 7)
    assert page.request is not None
    assert (
        await state.resolve(scope, page.request.request_id, ["old"], revision=6)
    ).snapshot is None
    assert await state.current(scope) is None

    member = PermissionScope.memberships("ana")
    request = (await state.admit(member)).request
    assert request is not None
    assert (await state.resolve(member, request.request_id, [str(server)])).snapshot == (
        str(server),
    )
    now += timedelta(hours=11)
    assert await state.current(member) == (str(server),)
    now += timedelta(hours=1)
    assert await state.current(member) is None


async def test_startup_revalidates_audience_with_unexpired_waiters(postgres_sessions):
    now = datetime.now(UTC)
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", clock=lambda: now)
    revived = SqlAlchemyPushPermissionState(postgres_sessions, "test", clock=lambda: now)
    server, channel = uuid4(), uuid4()
    scope = PermissionScope.channel(server, channel)
    event = ChannelMessagePush(uuid4(), server, channel, "author", "sample")
    original = (await state.admit(scope, event)).request
    assert original is not None
    assert (await state.resolve(scope, original.request_id, ["old"])).pending == (event,)
    await revived.mark_reader_snapshots_suspect()
    assert await state.current(scope) is None
    retried = await revived.resolve(scope, original.request_id, ["old"])
    assert retried.snapshot is None and retried.request is not None
    assert (await state.resolve(scope, original.request_id, ["old"])).request == retried.request
    now += timedelta(seconds=15)
    assert (await revived.resolve(scope, retried.request.request_id, ["new"])).snapshot is None
    assert await revived.current(scope) is None


async def test_another_replica_publishes_after_a_failed_publish(postgres_sessions):
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    other_state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    bus, delivery = AsyncMock(), AsyncMock()
    broken = DurableChannelPush(state, bus, delivery)
    other = DurableChannelPush(other_state, bus, delivery)
    server, channel = uuid4(), uuid4()
    event = ChannelMessagePush(uuid4(), server, channel, "autor", "hola")
    bus.readers.side_effect = [TimeoutError(), None]

    with pytest.raises(PermissionStateUnavailable):
        await broken.message(event)
    request_id = bus.readers.call_args.args[0]
    await other.message(event)
    assert bus.readers.await_count == 2
    assert bus.readers.call_args.args[0] == request_id
    await other.readers(request_id, server, channel, ["ana"], None)
    await broken.readers(request_id, server, channel, ["ana"], None)
    delivery.execute_channel.assert_awaited_once_with(event, ["ana"])


async def test_message_retries_startup_revalidation_with_same_correlation(postgres_sessions):
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    server, channel = uuid4(), uuid4()
    scope = PermissionScope.channel(server, channel)
    first = ChannelMessagePush(uuid4(), server, channel, "autor", "first")
    original = (await state.admit(scope, first)).request
    assert original is not None
    await state.resolve(scope, original.request_id, ["ana"])
    await state.delivered(scope, original.request_id, first.message_id)
    await state.mark_reader_snapshots_suspect()

    second = ChannelMessagePush(uuid4(), server, channel, "autor", "second")
    replacement = (await state.admit(scope, second)).request
    assert replacement is not None and replacement.request_id != original.request_id
    assert (await state.admit(scope, second)).request == replacement


async def test_channel_invalidation_is_atomic_and_replays_preserve_new_snapshot(postgres_sessions):
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    other = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    server = uuid4()
    changed, untouched = (PermissionScope.channel(server, uuid4()) for _ in range(2))
    member = PermissionScope.memberships("ana")
    for scope in (changed, untouched, member):
        request = (await state.admit(scope)).request
        assert request is not None
        await state.resolve(scope, request.request_id, ["current"])
    pending = PermissionScope.channel(server, uuid4())
    request = (await state.admit(pending)).request
    assert request is not None

    event = AuthorizationChange(uuid4(), server, (UUID(changed.subject), UUID(pending.subject)), ())
    applied = await asyncio.gather(
        state.apply_authorization_change(event), other.apply_authorization_change(event)
    )
    assert sorted(applied) == [False, True]
    assert await state.current(changed) is None
    assert await state.current(untouched) == ("current",)
    assert await state.current(member) == ("current",)
    assert (await state.resolve(pending, request.request_id, ["old"])).snapshot is None

    request = (await state.admit(changed)).request
    assert request is not None
    await state.resolve(changed, request.request_id, ["new"])
    assert not await other.apply_authorization_change(event)
    assert await state.current(changed) == ("new",)


async def test_membership_invalidation_fences_only_affected_accounts(postgres_sessions):
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    server = uuid4()
    affected = PermissionScope.memberships("ana")
    unaffected = PermissionScope.memberships("bea")
    for scope in (affected, unaffected):
        request = (await state.admit(scope)).request
        assert request is not None
        await state.resolve(scope, request.request_id, [str(server)])
    event = AuthorizationChange(uuid4(), server, (), ("ana",))
    assert await state.apply_authorization_change(event)
    assert await state.current(affected) is None
    assert await state.current(unaffected) == (str(server),)


async def test_inbox_is_rolled_back_when_invalidation_fails(postgres_sessions):
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test")
    server, channel = uuid4(), uuid4()
    scope = PermissionScope.channel(server, channel)
    request = (await state.admit(scope)).request
    assert request is not None
    await state.resolve(scope, request.request_id, ["reader"])
    async with postgres_sessions.begin() as session:
        await session.execute(
            text(
                "ALTER TABLE push_permission_lookups ADD CONSTRAINT qa_failed_invalidation"
                f" CHECK (owner <> '{server}' OR snapshot IS NOT NULL)"
            )
        )
    event = AuthorizationChange(uuid4(), server, (channel,), ())
    with pytest.raises(PermissionStateUnavailable):
        await state.apply_authorization_change(event)
    assert await state.current(scope) == ("reader",)
    async with postgres_sessions.begin() as session:
        await session.execute(
            text("ALTER TABLE push_permission_lookups DROP CONSTRAINT qa_failed_invalidation")
        )
    assert await state.apply_authorization_change(event)
    assert await state.current(scope) is None
