"""Tests del publicador de cambios de estado de actividad."""

from unittest.mock import AsyncMock

import pytest

from app.adapter.outbound.messaging.presence_publisher import RabbitPresencePublisher
from app.application.model.notification import PresenceRefreshFrame, UserAudience


@pytest.mark.asyncio
async def test_notifies_the_owner_and_requests_the_servers_audience() -> None:
    audiences = AsyncMock()
    audiences.publish_to_user.return_value = False
    servers = AsyncMock()

    await RabbitPresencePublisher(audiences, servers).publish("ana")

    username, event_id, frame = audiences.publish_to_user.await_args.args
    assert username == "ana"
    assert frame == PresenceRefreshFrame(username="ana")
    servers_event_id, notices = servers.execute.await_args.args
    assert servers_event_id == event_id
    assert notices[0].audience == UserAudience(username="ana")
    assert notices[0].frame == frame
