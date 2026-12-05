"""Tests del aviso de estado de actividad: evento de User, membresías y reglas de audiencia."""

import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.messaging.notification_contracts import AudienceNotice
from app.adapter.messaging.notification_registry import build_notification_registry
from app.adapter.messaging.server_membership_contracts import (
    USER_SERVERS_MEMBERSHIP_RESPONSE_KEY,
    USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE,
)
from app.application.model.notification import (
    ChannelAudience,
    PresenceRefreshFrame,
    ServerAudience,
    UserAudience,
)
from app.application.service.presence import PresenceService
from tests.support_presence import FakeStateSource, InMemoryPresenceStore, RecordingPublisher

QUEUE = "messaging.realtime.users.presence"
ROUTE = "users.presence.state-changed.v1"


def _event(state: str, username: str = "ana") -> bytes:
    return json.dumps(
        {
            "eventId": str(uuid4()),
            "source": "users",
            "type": "state-changed",
            "version": 1,
            "payload": {"username": username, "state": state},
        }
    ).encode()


def _delivery(route: str) -> SimpleNamespace:
    return SimpleNamespace(raw_message=SimpleNamespace(routing_key=route), ack=AsyncMock())


async def _presence_with(username: str) -> PresenceService:
    store = InMemoryPresenceStore()
    service = PresenceService(
        store,
        FakeStateSource({username: "ONLINE"}),
        RecordingPublisher(),
        connection_ttl_seconds=60,
        offline_grace_seconds=10,
    )
    await service.connected(username, "c1")
    return service


@pytest.mark.asyncio
async def test_a_visible_state_change_notifies_the_owner_and_requests_servers() -> None:
    presence = await _presence_with("ana")
    requests = AsyncMock()
    requests.request_memberships.return_value = True
    publisher = AsyncMock()
    publisher.publish_to_user.return_value = True
    consumer = NotificationConsumer(
        build_notification_registry(requests, lambda: presence), publisher
    )

    message = _delivery(ROUTE)
    await consumer.process(QUEUE, _event("DO_NOT_DISTURB"), message)

    message.ack.assert_awaited_once()
    username, _, frame = publisher.publish_to_user.await_args.args
    assert (username, frame) == ("ana", PresenceRefreshFrame(username="ana"))
    query = requests.request_memberships.await_args.args[0]
    assert query.username == "ana"
    assert query.context["frame"] == {"type": "presence-refresh", "username": "ana"}


@pytest.mark.asyncio
async def test_no_notice_without_a_visible_change_or_without_presence() -> None:
    publisher = AsyncMock()
    presence = await _presence_with("ana")
    consumer = NotificationConsumer(build_notification_registry(None, lambda: presence), publisher)
    await consumer.process(QUEUE, _event("ONLINE"), _delivery(ROUTE))

    disabled = NotificationConsumer(build_notification_registry(None, lambda: None), publisher)
    await disabled.process(QUEUE, _event("HIDDEN"), _delivery(ROUTE))

    publisher.publish_to_user.assert_not_awaited()


@pytest.mark.asyncio
async def test_membership_response_spreads_the_presence_notice_to_each_server() -> None:
    servers = [str(uuid4()), str(uuid4())]
    body = {
        "eventId": str(uuid4()),
        "source": "server",
        "type": "user-servers-membership-response",
        "version": 1,
        "correlationId": str(uuid4()),
        "payload": {
            "username": "ana",
            "status": "resolved",
            "serverIds": servers,
            "context": {
                "eventId": str(uuid4()),
                "frame": {"type": "presence-refresh", "username": "ana"},
            },
        },
    }
    publisher = AsyncMock()
    publisher.publish_to_server.return_value = True
    consumer = NotificationConsumer(build_notification_registry(), publisher)

    await consumer.process(
        USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE,
        json.dumps(body).encode(),
        _delivery(USER_SERVERS_MEMBERSHIP_RESPONSE_KEY),
    )

    published = {str(call.args[0]) for call in publisher.publish_to_server.await_args_list}
    assert published == set(servers)


def test_presence_notice_goes_to_users_or_servers_but_never_to_a_channel() -> None:
    frame = PresenceRefreshFrame(username="ana")
    AudienceNotice(eventId=uuid4(), audience=UserAudience(username="ana"), frame=frame)
    AudienceNotice(eventId=uuid4(), audience=UserAudience(username="bruno"), frame=frame)
    AudienceNotice(eventId=uuid4(), audience=ServerAudience(serverId=uuid4()), frame=frame)

    with pytest.raises(ValueError):
        AudienceNotice(eventId=uuid4(), audience=ChannelAudience(channelId=uuid4()), frame=frame)
