import asyncio
from datetime import timedelta
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.outbound.persistence.binding_projection import SqlAlchemyBindingProjection
from app.adapter.outbound.persistence.permission_protocol import PermissionProtocolStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.adapter.outbound.persistence.push_permission_state import SqlAlchemyPushPermissionState
from app.application.port.outbound.push_permission_state import (
    AuthorizationChange,
    PermissionChange,
    PermissionScope,
)
from app.application.service.permission_work import PermissionWork
from app.application.service.push_installations import PushInstallations


async def test_generation_assignments_are_idempotent_and_old_snapshots_are_fenced(
    postgres_sessions,
):
    protocol = PermissionProtocolStore(postgres_sessions, "test")
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", protocol=protocol)
    scope = PermissionScope.channel(uuid4(), uuid4())
    old = (await state.admit(scope)).request
    assert old is not None
    await state.resolve(scope, old.request_id, ["before"], revision=42)

    request, another = uuid4(), uuid4()
    first, replay = await asyncio.gather(
        protocol.allocate(request, "2026-11-25"),
        protocol.allocate(request, "2026-11-25"),
    )
    assert first == replay == 2
    assert await protocol.allocate(another, "2026-11-26") == 3
    assert await protocol.activate(uuid4(), "unknown", 3) == 1
    assert await state.current(scope) == ("before",)
    assert await protocol.activate(uuid4(), "2026-11-26", 3) == 3
    assert await protocol.activate(uuid4(), "2026-11-25", 2) == 3
    assert await state.current(scope) is None
    assert (await state.resolve(scope, old.request_id, ["late"], revision=43)).snapshot is None
    new = (await state.admit(scope)).request
    assert new is not None and new.epoch == 3
    applied = await state.resolve(scope, new.request_id, ["after"], revision=30, epoch=3)
    assert applied.snapshot == ("after",)


async def test_replay_publishes_same_result_and_requires_a_current_revision(postgres_sessions):
    protocol = PermissionProtocolStore(postgres_sessions, "test")
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", protocol=protocol)
    assert await protocol.allocate(uuid4(), "first") == 2
    assert await protocol.activate(uuid4(), "first", 2) == 2

    async def results():
        return [
            item
            for item in await protocol.publications(100)
            if item.routing_key == "notifications.permissions.result.v2"
        ]

    event = AuthorizationChange(uuid4(), uuid4(), (), ("ana",))
    assert await state.accept(PermissionChange(event, 1, {"ana": 42}, 1)) == ()
    assert (await results())[0].body["payload"]["status"] == "GENERACION_PASADA"
    obligation = PermissionChange(event, 2, {"ana": 42}, 1)
    assert await state.accept(obligation) == ("ana",)
    scope = PermissionScope.memberships("ana")
    lookup = (await state.admit(scope)).request
    assert lookup is not None
    response = await state.resolve(scope, lookup.request_id, [], revision=41, epoch=2)
    assert response.snapshot is None
    assert not any(item.body["payload"]["status"] == "applied" for item in await results())
    assert response.request is not None
    lookup = response.request
    await state.resolve(scope, lookup.request_id, [], revision=43, epoch=2)
    applied = next(item for item in await results() if item.body["payload"]["status"] == "applied")
    await protocol.confirm_publication(applied)
    assert await state.accept(obligation) == ()
    replay = next(item for item in await results() if item.body["payload"]["status"] == "applied")
    assert replay.event_id == applied.event_id
    await protocol.confirm_publication(applied)
    assert replay in await results()


async def test_incremental_bindings_survive_until_last_account_loses_its_or(
    postgres_engine, postgres_sessions
):
    protocol = PermissionProtocolStore(postgres_sessions, "test")
    state = SqlAlchemyPushPermissionState(postgres_sessions, "test", protocol=protocol)
    bindings = SqlAlchemyBindingProjection(
        postgres_engine, postgres_sessions, "test", dm_enabled=True
    )
    installs = PushInstallations(
        SqlAlchemyPushInstallationRepository(postgres_sessions), "test", timedelta(days=15)
    )
    await bindings.bootstrap()
    server = uuid4()
    owners = {}
    for name in ("ana", "bea"):
        device, sid = uuid4(), uuid4()
        version = await installs.register(device, name, sid, "android", f"token-{name}", None)
        owners[name] = device, sid, version
        scope = PermissionScope.memberships(name)
        lookup = (await state.admit(scope)).request
        assert lookup is not None
        await state.resolve(scope, lookup.request_id, [str(server)])

    async def drain():
        async with bindings.guard() as owned:
            assert owned
            while (work := await bindings.reconcile_account()) is not None:
                assert not work.needs_memberships
        effects = await bindings.effects(10)
        for effect in effects:
            await bindings.confirm_effect(effect)
        return {(effect.kind, effect.target, effect.desired) for effect in effects}

    assert await drain() == {
        ("dm", "ana", True),
        ("dm", "bea", True),
        ("server", str(server), True),
    }
    device, sid, version = owners["ana"]
    await installs.set_paused(device, "ana", sid, version, True)
    assert await drain() == {("dm", "ana", False)}
    device, sid, version = owners["bea"]
    await installs.unregister(device, "bea", sid, version)
    assert await drain() == {("dm", "bea", False), ("server", str(server), False)}
    assert await drain() == set()


async def test_binding_guard_is_exclusive_and_recovers_after_failure(
    postgres_engine, postgres_sessions
):
    first = SqlAlchemyBindingProjection(postgres_engine, postgres_sessions, "test", dm_enabled=True)
    other = SqlAlchemyBindingProjection(postgres_engine, postgres_sessions, "test", dm_enabled=True)
    await first.bootstrap()

    with pytest.raises(RuntimeError):
        async with first.guard() as owned:
            assert owned
            async with other.guard() as contended:
                assert not contended
            await first.mark_account("ana")
            raise RuntimeError("worker interrupted")

    async with other.guard() as owned:
        assert owned
        work = await other.reconcile_account()
        assert work is not None and work.username == "ana"
        assert await other.reconcile_account() is None


async def test_publication_survives_worker_failure_after_commit(postgres_engine, postgres_sessions):
    protocol = PermissionProtocolStore(postgres_sessions, "test")
    projection = SqlAlchemyBindingProjection(
        postgres_engine, postgres_sessions, "test", dm_enabled=False
    )
    await projection.bootstrap()
    assert await protocol.allocate(uuid4(), "daily-2026-11-25") == 2
    publish = AsyncMock(side_effect=[TimeoutError(), None])
    worker = PermissionWork(projection, protocol, AsyncMock(), AsyncMock(), publish, AsyncMock())

    with pytest.raises(TimeoutError):
        await worker.drain()
    item = (await protocol.publications(10))[0]
    replacement = PermissionWork(
        projection, protocol, AsyncMock(), AsyncMock(), publish, AsyncMock()
    )
    assert await replacement.drain()
    assert publish.await_args.args == (item,)
    assert await protocol.publications(10) == []
