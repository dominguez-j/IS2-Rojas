from dataclasses import replace
from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest

from app.adapter.inbound.web.connection_registry import (
    SESSION_REVOKED_CLOSE_CODE,
    ConnectionRegistry,
)
from app.application.model.message import SCOPE_DM, Message
from app.application.model.read_state import VisibleChannel
from tests.support import FakeChannelBindings, stored_message


class _Socket:
    def __init__(self) -> None:
        self.frames: list[dict[str, object]] = []
        self.closed: list[tuple[int, str]] = []

    async def send_json(self, frame: dict[str, object]) -> None:
        self.frames.append(frame)

    async def close(self, code: int = 1000, reason: str | None = None) -> None:
        self.closed.append((code, reason or ""))


def _dm() -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_DM,
        scope_id=uuid4(),
        author_username="lucia",
        content="hola",
        created_at=datetime.now(UTC),
        seq=1,
    )


@pytest.mark.asyncio
async def test_deliver_dm_only_reaches_the_target_username() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    first = _Socket()
    second = _Socket()
    other = _Socket()
    await registry.add(first, "lucia", uuid4())  # type: ignore[arg-type]
    await registry.add(second, "Lucia", uuid4())  # type: ignore[arg-type]
    await registry.add(other, "mateo", uuid4())  # type: ignore[arg-type]

    await registry.deliver_dm(_dm(), "LUCIA")

    assert [frame["type"] for frame in first.frames] == ["message.created"]
    assert [frame["type"] for frame in second.frames] == ["message.created"]
    assert other.frames == []


@pytest.mark.asyncio
async def test_removing_a_socket_stops_receiving_dms() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    socket = _Socket()
    await registry.add(socket, "lucia", uuid4())  # type: ignore[arg-type]

    await registry.remove(socket)  # type: ignore[arg-type]
    await registry.deliver_dm(_dm(), "lucia")

    assert socket.frames == []


@pytest.mark.asyncio
async def test_deliver_dm_updated_only_reaches_the_target_username() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    target = _Socket()
    other = _Socket()
    await registry.add(target, "mateo", uuid4())  # type: ignore[arg-type]
    await registry.add(other, "nico", uuid4())  # type: ignore[arg-type]
    message = replace(
        _dm(),
        content="editado",
        edited_at=datetime.now(UTC) + timedelta(minutes=1),
    )

    await registry.deliver_dm_updated(message, "mateo")

    assert target.frames[0]["type"] == "message.updated"
    assert target.frames[0]["message"]["conversationId"] == str(message.scope_id)  # type: ignore[index]
    assert other.frames == []


@pytest.mark.asyncio
async def test_deliver_dm_deleted_only_reaches_the_target_username() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    target = _Socket()
    other = _Socket()
    await registry.add(target, "mateo", uuid4())  # type: ignore[arg-type]
    await registry.add(other, "nico", uuid4())  # type: ignore[arg-type]
    message = _dm()
    deleted_at = datetime.now(UTC)

    await registry.deliver_dm_deleted(
        conversation_id=message.scope_id,
        message_id=message.id,
        seq=message.seq or 1,
        deleted_at=deleted_at,
        target_username="mateo",
    )

    assert target.frames[0]["type"] == "message.deleted"
    assert target.frames[0]["conversationId"] == str(message.scope_id)
    assert "channelId" not in target.frames[0]
    assert other.frames == []


@pytest.mark.asyncio
async def test_deliver_mention_only_reaches_the_target_username() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    target = _Socket()
    other = _Socket()
    await registry.add(target, "mateo", uuid4())  # type: ignore[arg-type]
    await registry.add(other, "nico", uuid4())  # type: ignore[arg-type]
    server_id = uuid4()
    message = replace(_dm(), scope_type="channel", scope_id=uuid4())

    await registry.deliver_mention(message, "Mateo", server_id)

    assert [frame["type"] for frame in target.frames] == ["mention.created"]
    assert target.frames[0]["serverId"] == str(server_id)
    assert target.frames[0]["channelId"] == str(message.scope_id)
    assert other.frames == []


@pytest.mark.asyncio
async def test_revoke_session_closes_only_the_sockets_of_that_session() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    session_id = uuid4()
    first = _Socket()
    second = _Socket()
    other = _Socket()
    await registry.add(first, "lucia", session_id)  # type: ignore[arg-type]
    await registry.add(second, "lucia", session_id)  # type: ignore[arg-type]
    await registry.add(other, "mateo", uuid4())  # type: ignore[arg-type]

    closed = await registry.revoke_session(session_id)

    assert closed == 2
    assert first.closed == [(SESSION_REVOKED_CLOSE_CODE, "session revoked")]
    assert second.closed == [(SESSION_REVOKED_CLOSE_CODE, "session revoked")]
    assert other.closed == []


@pytest.mark.asyncio
async def test_revoke_session_is_idempotent() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    session_id = uuid4()
    socket = _Socket()
    await registry.add(socket, "lucia", session_id)  # type: ignore[arg-type]

    assert await registry.revoke_session(session_id) == 1
    assert await registry.revoke_session(session_id) == 0
    assert socket.closed == [(SESSION_REVOKED_CLOSE_CODE, "session revoked")]


@pytest.mark.asyncio
async def test_a_removed_socket_is_not_revoked() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    session_id = uuid4()
    socket = _Socket()
    await registry.add(socket, "lucia", session_id)  # type: ignore[arg-type]

    await registry.remove(socket)  # type: ignore[arg-type]

    assert await registry.revoke_session(session_id) == 0
    assert socket.closed == []


@pytest.mark.asyncio
async def test_session_ids_are_unique_and_ignore_removed_sockets() -> None:
    registry = ConnectionRegistry(max_subscriptions=10, bindings=FakeChannelBindings())
    first_session = uuid4()
    second_session = uuid4()
    await registry.add(_Socket(), "lucia", first_session)  # type: ignore[arg-type]
    await registry.add(_Socket(), "lucia", first_session)  # type: ignore[arg-type]
    removed = _Socket()
    await registry.add(removed, "mateo", second_session)  # type: ignore[arg-type]

    await registry.remove(removed)  # type: ignore[arg-type]

    assert await registry.session_ids() == [first_session]


class _ServerWatchBindings:
    def __init__(self) -> None:
        self.acquired: list[object] = []
        self.released: list[object] = []

    async def acquire(self, server_id: object) -> None:
        self.acquired.append(server_id)

    async def release(self, server_id: object) -> None:
        self.released.append(server_id)


class _AllowServerWatch:
    async def authorize_server_watch(self, server_id: object, username: str) -> None:
        return None


@pytest.mark.asyncio
async def test_revoking_server_access_stops_messages_activity_and_watch_of_that_server() -> None:
    # Al banear a alguien, su socket abierto no puede seguir recibiendo lo que pasa en el servidor.
    bindings = FakeChannelBindings()
    watch_bindings = _ServerWatchBindings()
    registry = ConnectionRegistry(
        max_subscriptions=5, bindings=bindings, server_watch_bindings=watch_bindings
    )
    banned_server, other_server = uuid4(), uuid4()
    banned_channel, banned_watched, other_channel = uuid4(), uuid4(), uuid4()
    socket = _Socket()
    await registry.add(socket, "lucia", uuid4())  # type: ignore[arg-type]
    await registry.subscribe(socket, banned_channel, banned_server)  # type: ignore[arg-type]
    await registry.subscribe(socket, other_channel, other_server)  # type: ignore[arg-type]
    await registry.watch(
        socket,  # type: ignore[arg-type]
        [
            VisibleChannel(channel_id=banned_watched, server_id=banned_server),
            VisibleChannel(channel_id=other_channel, server_id=other_server),
        ],
    )
    await registry.set_server_watch(socket, banned_server, _AllowServerWatch())  # type: ignore[arg-type]

    affected = await registry.revoke_server_access("Lucia", banned_server)

    assert affected == 1
    await registry.deliver(stored_message(seq=1, channel_id=banned_channel, author="ana"))
    await registry.deliver(stored_message(seq=2, channel_id=banned_watched, author="ana"))
    assert socket.frames == []
    await registry.deliver(stored_message(seq=3, channel_id=other_channel, author="ana"))
    assert [frame["type"] for frame in socket.frames] == ["message.created"]
    assert (banned_channel, "subscription") in bindings.released
    assert (banned_watched, "watch") in bindings.released
    assert (other_channel, "subscription") not in bindings.released
    assert watch_bindings.released == [banned_server]


@pytest.mark.asyncio
async def test_revoking_server_access_does_not_touch_other_users() -> None:
    bindings = FakeChannelBindings()
    registry = ConnectionRegistry(max_subscriptions=5, bindings=bindings)
    server_id, channel_id = uuid4(), uuid4()
    banned, other = _Socket(), _Socket()
    await registry.add(banned, "lucia", uuid4())  # type: ignore[arg-type]
    await registry.add(other, "ana", uuid4())  # type: ignore[arg-type]
    await registry.subscribe(banned, channel_id, server_id)  # type: ignore[arg-type]
    await registry.subscribe(other, channel_id, server_id)  # type: ignore[arg-type]

    assert await registry.revoke_server_access("lucia", server_id) == 1
    assert await registry.revoke_server_access("lucia", server_id) == 0

    await registry.deliver(stored_message(seq=1, channel_id=channel_id, author="mateo"))
    assert banned.frames == []
    assert [frame["type"] for frame in other.frames] == ["message.created"]
