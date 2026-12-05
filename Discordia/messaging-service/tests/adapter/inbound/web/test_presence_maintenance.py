"""Tests de las tareas periódicas del estado de actividad."""

import asyncio
from contextlib import suppress
from unittest.mock import AsyncMock

import pytest

from app.adapter.inbound.web.presence_connections import LocalPresenceConnections
from app.adapter.inbound.web.presence_maintenance import PresenceMaintenance


@pytest.mark.asyncio
async def test_renews_local_connections_and_sweeps_even_after_failures() -> None:
    presence = AsyncMock()
    presence.refresh.side_effect = [RuntimeError("redis caído"), None, None, None]
    presence.sweep.side_effect = RuntimeError("redis caído")
    connections = LocalPresenceConnections()
    connections.add("c1", "ana")

    task = asyncio.create_task(
        PresenceMaintenance(presence, connections, refresh_seconds=0, sweep_seconds=0.01).run()
    )
    await asyncio.sleep(0.05)
    task.cancel()
    with suppress(asyncio.CancelledError):
        await task

    assert presence.refresh.await_count >= 2
    assert presence.refresh.await_args.args == ([("ana", "c1")],)
    assert presence.sweep.await_count >= 2
