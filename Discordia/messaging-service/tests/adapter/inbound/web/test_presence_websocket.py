"""Tests del estado de actividad por WebSocket: conexión, desconexión y consulta."""

from dataclasses import replace
from uuid import uuid4

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.presence_connections import LocalPresenceConnections
from app.adapter.inbound.web.websocket import websocket_router
from app.application.service.presence import PresenceService
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
)
from tests.support_presence import FakeStateSource, InMemoryPresenceStore, RecordingPublisher


def _client(presence: PresenceService | None, connections=None):
    dependencies = replace(
        messaging_dependencies(FakeMessageRepository(), FakeChannelAccess(channel_access())),
        presence=presence,
        presence_connections=connections or LocalPresenceConnections(),
    )
    app = FastAPI()
    app.include_router(websocket_router(lambda: dependencies))
    return TestClient(app)


def _presence(store: InMemoryPresenceStore, publisher: RecordingPublisher) -> PresenceService:
    return PresenceService(
        store,
        FakeStateSource({"lucia": "ONLINE", "mateo": "DO_NOT_DISTURB"}),
        publisher,
        connection_ttl_seconds=60,
        offline_grace_seconds=10,
    )


def test_connection_marks_the_user_online_and_disconnection_schedules_the_check() -> None:
    store, publisher, connections = InMemoryPresenceStore(), RecordingPublisher(), None
    connections = LocalPresenceConnections()
    client = _client(_presence(store, publisher), connections)

    with client.websocket_connect(f"/api/v1/ws?access_token={access_token('lucia')}") as socket:
        socket.receive_json()
        assert len(connections.snapshot()) == 1
        assert publisher.published == ["lucia"]
        request_id = str(uuid4())
        socket.send_json(
            {"type": "presence.query", "requestId": request_id, "usernames": ["lucia", "nadie"]}
        )
        assert socket.receive_json() == {
            "type": "presence.statuses",
            "requestId": request_id,
            "statuses": {"lucia": "online", "nadie": "offline"},
        }

    assert connections.snapshot() == []
    assert store.connections["lucia"] == {}
    assert "lucia" in store.checks


def test_query_is_validated_and_reports_when_presence_is_unavailable() -> None:
    with _client(None).websocket_connect(
        f"/api/v1/ws?access_token={access_token('lucia')}"
    ) as socket:
        socket.receive_json()
        request_id = str(uuid4())
        socket.send_json({"type": "presence.query", "requestId": request_id, "usernames": []})
        invalid = socket.receive_json()
        assert (invalid["code"], invalid["requestId"]) == ("invalid_payload", request_id)

        socket.send_json({"type": "presence.query", "requestId": request_id, "usernames": ["a"]})
        unavailable = socket.receive_json()
        assert (unavailable["code"], unavailable["requestId"]) == (
            "presence_unavailable",
            request_id,
        )


def test_presence_failures_do_not_break_the_chat() -> None:
    class BrokenStore(InMemoryPresenceStore):
        async def add_connection(self, *args) -> None:
            raise RuntimeError("redis caído")

        async def remove_connection(self, *args) -> None:
            raise RuntimeError("redis caído")

    client = _client(_presence(BrokenStore(), RecordingPublisher()))

    with client.websocket_connect(f"/api/v1/ws?access_token={access_token('lucia')}") as socket:
        assert socket.receive_json()["type"] == "ready"
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}
