from unittest.mock import AsyncMock, Mock

import pytest

from app.application.service import permission_work
from app.application.service.permission_work import PermissionWork


class Finished(Exception):
    pass


async def test_recovery_retries_then_sleeps_until_boundary(monkeypatch):
    recovery = AsyncMock()
    recovery.stage_window.side_effect = [ConnectionError, False, True]
    worker = PermissionWork(Mock(), Mock(), AsyncMock(), AsyncMock(), AsyncMock(), recovery)
    sleeps = AsyncMock(side_effect=[None, None, Finished])
    monkeypatch.setattr(permission_work, "sleep", sleeps)
    monkeypatch.setattr(permission_work, "time", lambda: 3600)

    with pytest.raises(Finished):
        await worker._run_recovery("bindings")

    assert [call.args[0] for call in sleeps.await_args_list] == [120, 240, 39_600]
    assert worker._ready.is_set()


async def test_completed_window_on_another_replica_keeps_worker_idle(monkeypatch):
    recovery = AsyncMock()
    recovery.stage_window.return_value = None
    worker = PermissionWork(Mock(), Mock(), AsyncMock(), AsyncMock(), AsyncMock(), recovery)
    sleeps = AsyncMock(side_effect=Finished)
    monkeypatch.setattr(permission_work, "sleep", sleeps)
    monkeypatch.setattr(permission_work, "time", lambda: 3600)

    with pytest.raises(Finished):
        await worker._run_recovery("memberships")

    sleeps.assert_awaited_once_with(39_600)
    recovery.stage_window.assert_awaited_once_with("memberships")
    assert not worker._ready.is_set()


async def test_permission_worker_keeps_its_short_retry_cap_and_resets_after_draining(monkeypatch):
    worker = PermissionWork(Mock(), Mock(), AsyncMock(), AsyncMock(), AsyncMock(), AsyncMock())
    outcomes = iter([False] * 9 + [True, False])

    async def drain():
        completed = next(outcomes)
        if completed:
            worker.request()
        return completed

    sleeps = AsyncMock(side_effect=[None] * 9 + [Finished])
    monkeypatch.setattr(worker, "drain", drain)
    monkeypatch.setattr(permission_work, "sleep", sleeps)

    with pytest.raises(Finished):
        await worker._run_worker()

    assert [call.args[0] for call in sleeps.await_args_list] == [
        0.25,
        0.5,
        1,
        2,
        4,
        8,
        16,
        30,
        30,
        0.25,
    ]
