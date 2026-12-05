from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from starlette.websockets import WebSocketDisconnect

from app.adapter.inbound.web.websocket import (
    TOKEN_CLOSE_CODE,
    _close_on_expiry,
    websocket_router,
)
from app.application.errors import (
    ChannelAccessUnavailableError,
    ChannelBindingError,
    ChannelNotFoundError,
    MessagePersistenceError,
)
from app.application.model.message import Message
from app.application.model.read_state import VisibleChannel
from tests.support import (
    FakeChannelAccess,
    FakeChannelBindings,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")


def _client(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
    *,
    resync_limit: int = 200,
    bindings: FakeChannelBindings | None = None,
) -> TestClient:
    dependencies = messaging_dependencies(
        repository,
        access,
        resync_limit=resync_limit,
        bindings=bindings,
    )
    app = FastAPI()
    app.include_router(websocket_router(lambda: dependencies))
    return TestClient(app)


def _url(token: str) -> str:
    return f"/api/v1/ws?access_token={token}"


def _subscribe(
    socket,
    channel_id: UUID = CHANNEL_ID,
    *,
    after_seq: int | None = None,
    after_change_seq: int | None = None,
) -> None:
    frame: dict[str, object] = {"type": "subscribe", "channelId": str(channel_id)}
    if after_seq is not None:
        frame["afterSeq"] = after_seq
    if after_change_seq is not None:
        frame["afterChangeSeq"] = after_change_seq
    socket.send_json(frame)


def test_ready_frame_identifies_the_authenticated_user() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        assert socket.receive_json() == {"type": "ready", "username": "lucia"}


def test_invalid_token_closes_the_connection() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with (
        pytest.raises(WebSocketDisconnect) as error,
        client.websocket_connect(_url("garbage")) as socket,
    ):
        socket.receive_json()

    assert error.value.code == TOKEN_CLOSE_CODE


def test_ping_is_answered_with_pong() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_channel_message_exposes_pending_attachment_on_both_websockets() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))
    upload_id = str(uuid4())
    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as recipient,
    ):
        assert sender.receive_json()["type"] == "ready"
        assert recipient.receive_json()["type"] == "ready"
        _subscribe(recipient)
        assert recipient.receive_json()["type"] == "subscribed"
        sender.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "Informe",
                "nonce": str(uuid4()),
                "attachmentUploadId": upload_id,
            }
        )
        ack = sender.receive_json()
        received = recipient.receive_json()
        assert ack["type"] == "ack"
        assert received["type"] == "message.created"
        assert received["message"]["id"] == ack["messageId"]
        assert (
            ack["attachment"]
            == received["message"]["attachment"]
            == {
                "uploadId": upload_id,
                "status": "pending",
            }
        )


def test_invalid_json_returns_an_error_and_keeps_the_connection() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_text("{not-json")
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "invalid_payload"

        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_unknown_frame_type_returns_invalid_payload() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json({"type": "message.explode"})
        error = socket.receive_json()
        assert error["code"] == "invalid_payload"


def test_subscribe_confirms_the_channel() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        assert socket.receive_json() == {
            "type": "subscribed",
            "channelId": str(CHANNEL_ID),
            "resynced": False,
        }


def test_subscribe_without_permission_returns_forbidden() -> None:
    access = FakeChannelAccess(channel_access(permissions=frozenset()))
    client = _client(FakeMessageRepository(), access)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "forbidden"


def test_subscribe_to_a_missing_channel_returns_channel_not_found() -> None:
    access = FakeChannelAccess(ChannelNotFoundError("nope"))
    client = _client(FakeMessageRepository(), access)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        error = socket.receive_json()
        assert error["code"] == "channel_not_found"


def test_subscribe_with_after_seq_replays_the_delta_in_order() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, content="previo"),
        stored_message(seq=2, channel_id=CHANNEL_ID, content="perdido"),
        stored_message(
            seq=3,
            channel_id=CHANNEL_ID,
            content="borrado",
            deleted_at=datetime.now(UTC),
        ),
        stored_message(seq=4, channel_id=CHANNEL_ID, content="nuevo"),
    )
    client = _client(repository, access)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket, after_seq=2)
        assert socket.receive_json() == {
            "type": "subscribed",
            "channelId": str(CHANNEL_ID),
            "resynced": True,
        }

        tombstone = socket.receive_json()
        assert tombstone["type"] == "message.deleted"
        assert tombstone["seq"] == 3
        assert tombstone["channelId"] == str(CHANNEL_ID)
        assert tombstone["deletedAt"] is not None

        created = socket.receive_json()
        assert created["type"] == "message.created"
        assert created["message"]["seq"] == 4
        assert created["message"]["content"] == "nuevo"


def test_subscribe_with_after_change_seq_replays_old_edits() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    old = stored_message(seq=1, channel_id=CHANNEL_ID, content="editado", change_seq=4)
    repository.seed(
        old,
        stored_message(seq=2, channel_id=CHANNEL_ID, content="dos"),
        stored_message(seq=3, channel_id=CHANNEL_ID, content="tres"),
    )
    client = _client(repository, access)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket, after_seq=3, after_change_seq=3)
        assert socket.receive_json() == {
            "type": "subscribed",
            "channelId": str(CHANNEL_ID),
            "resynced": True,
        }
        updated = socket.receive_json()
        assert updated["type"] == "message.updated"
        assert updated["message"]["id"] == str(old.id)
        assert updated["message"]["content"] == "editado"
        assert updated["message"]["changeSeq"] == 4


def test_subscribe_with_a_large_delta_requires_resync() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    repository.seed(*(stored_message(seq=i, channel_id=CHANNEL_ID) for i in range(1, 5)))
    client = _client(repository, access, resync_limit=2)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket, after_seq=0)
        assert socket.receive_json() == {
            "type": "subscribed",
            "channelId": str(CHANNEL_ID),
            "resynced": False,
        }
        assert socket.receive_json() == {
            "type": "resync_required",
            "channelId": str(CHANNEL_ID),
            "reason": "delta_too_large",
        }


def test_negative_after_seq_is_rejected() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json({"type": "subscribe", "channelId": str(CHANNEL_ID), "afterSeq": -1})
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "invalid_payload"


def test_negative_after_change_seq_is_rejected() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "subscribe",
                "channelId": str(CHANNEL_ID),
                "afterSeq": 0,
                "afterChangeSeq": -1,
            }
        )
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "invalid_payload"


def test_message_is_acknowledged_and_delivered_to_subscribed_connections() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    client = _client(repository, access)

    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as receiver,
    ):
        sender.receive_json()
        receiver.receive_json()
        _subscribe(sender)
        sender.receive_json()
        _subscribe(receiver)
        receiver.receive_json()

        nonce = str(uuid4())
        sender.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": nonce,
            }
        )

        created = sender.receive_json()
        assert created["type"] == "message.created"
        assert created["message"]["author"] == "lucia"
        assert created["message"]["content"] == "hola"
        assert created["message"]["seq"] == 1

        ack = sender.receive_json()
        assert ack["type"] == "ack"
        assert ack["nonce"] == nonce
        assert ack["messageId"] == created["message"]["id"]
        assert ack["seq"] == 1

        assert receiver.receive_json() == created


def test_reusing_a_nonce_in_another_channel_returns_conflict_and_keeps_the_connection() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    client = _client(repository, access)
    nonce = str(uuid4())
    other_channel_id = uuid4()

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": nonce,
            }
        )
        ack = socket.receive_json()
        assert ack["type"] == "ack"
        assert ack["nonce"] == nonce

        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(other_channel_id),
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "nonce_conflict"
        assert error["nonce"] == nonce

        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


class _ExplodingMessageRepository(FakeMessageRepository):
    async def save_channel_message_if_absent(self, message: Message) -> tuple[Message, bool]:
        raise RuntimeError("base de datos caída")


def test_unexpected_persistence_error_returns_internal_error_and_keeps_the_connection() -> None:
    client = _client(_ExplodingMessageRepository(), FakeChannelAccess(channel_access()))
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "internal_error"
        assert error["nonce"] == nonce

        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_empty_message_is_rejected_with_the_nonce() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "   ",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "invalid_payload"
        assert error["nonce"] == nonce


def test_message_over_the_limit_is_rejected() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "x" * 2001,
                "nonce": str(uuid4()),
            }
        )
        error = socket.receive_json()
        assert error["code"] == "invalid_payload"


def test_sending_without_send_permission_returns_forbidden() -> None:
    access = FakeChannelAccess(channel_access(permissions=frozenset({"view_channels"})))
    client = _client(FakeMessageRepository(), access)
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["code"] == "forbidden"
        assert error["nonce"] == nonce


def test_sending_without_view_permission_returns_forbidden() -> None:
    access = FakeChannelAccess(channel_access(permissions=frozenset({"send_messages"})))
    client = _client(FakeMessageRepository(), access)
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["code"] == "forbidden"
        assert error["nonce"] == nonce


def test_unavailable_authorization_returns_internal_error() -> None:
    access = FakeChannelAccess(ChannelAccessUnavailableError("down"))
    client = _client(FakeMessageRepository(), access)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        error = socket.receive_json()
        assert error["code"] == "internal_error"


def test_author_deletes_the_message_and_subscribers_get_the_tombstone() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    client = _client(repository, access)

    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as receiver,
    ):
        sender.receive_json()
        receiver.receive_json()
        _subscribe(sender)
        sender.receive_json()
        _subscribe(receiver)
        receiver.receive_json()

        sender.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": str(uuid4()),
            }
        )
        created = sender.receive_json()
        sender.receive_json()  # ack del envío
        assert receiver.receive_json() == created

        delete_nonce = str(uuid4())
        sender.send_json(
            {
                "type": "message.delete",
                "messageId": created["message"]["id"],
                "nonce": delete_nonce,
            }
        )

        deleted = receiver.receive_json()
        assert deleted == {
            "type": "message.deleted",
            "messageId": created["message"]["id"],
            "channelId": str(CHANNEL_ID),
            "seq": created["message"]["seq"],
            "changeSeq": 2,
            "deletedAt": deleted["deletedAt"],
        }
        assert deleted["deletedAt"] is not None

        sender_frames = [sender.receive_json(), sender.receive_json()]
        sender_tombstone = next(f for f in sender_frames if f["type"] == "message.deleted")
        ack = next(f for f in sender_frames if f["type"] == "ack")
        assert sender_tombstone == deleted
        assert ack["nonce"] == delete_nonce
        assert ack["messageId"] == created["message"]["id"]
        assert repository.saved[0].is_deleted is True


def test_deleting_an_unknown_message_returns_not_found() -> None:
    client = _client(FakeMessageRepository(), FakeChannelAccess(channel_access()))
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        socket.send_json({"type": "message.delete", "messageId": str(uuid4()), "nonce": nonce})
        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "not_found"
        assert error["nonce"] == nonce


def test_deleting_someone_elses_message_without_permission_returns_forbidden() -> None:
    repository = FakeMessageRepository()
    message = stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia")
    repository.seed(message)
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"view_channels", "send_messages"}),
        )
    )
    client = _client(repository, access)
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token("mateo"))) as socket:
        socket.receive_json()
        socket.send_json({"type": "message.delete", "messageId": str(message.id), "nonce": nonce})
        error = socket.receive_json()
        assert error["code"] == "forbidden"
        assert error["nonce"] == nonce
        assert repository.saved[0].is_deleted is False


def test_moderator_with_manage_messages_deletes_someone_elses_message() -> None:
    repository = FakeMessageRepository()
    message = stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia")
    repository.seed(message)
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"view_channels", "manage_messages"}),
        )
    )
    client = _client(repository, access)
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token("mateo"))) as socket:
        socket.receive_json()
        socket.send_json({"type": "message.delete", "messageId": str(message.id), "nonce": nonce})
        ack = socket.receive_json()
        assert ack["type"] == "ack"
        assert ack["nonce"] == nonce
        assert ack["messageId"] == str(message.id)
        assert repository.saved[0].is_deleted is True
        assert repository.saved[0].deleted_by == "mateo"


def test_author_edits_the_message_and_subscribers_get_the_update() -> None:
    repository = FakeMessageRepository()
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID))
    client = _client(repository, access)

    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as receiver,
    ):
        sender.receive_json()
        receiver.receive_json()
        _subscribe(sender)
        sender.receive_json()
        _subscribe(receiver)
        receiver.receive_json()

        sender.send_json(
            {
                "type": "message.send",
                "channelId": str(CHANNEL_ID),
                "content": "hola",
                "nonce": str(uuid4()),
            }
        )
        created = sender.receive_json()
        sender.receive_json()  # ack del envío
        assert receiver.receive_json() == created

        edit_nonce = str(uuid4())
        sender.send_json(
            {
                "type": "message.edit",
                "messageId": created["message"]["id"],
                "content": "hola, che",
                "nonce": edit_nonce,
            }
        )

        updated = receiver.receive_json()
        assert updated["type"] == "message.updated"
        assert updated["message"] == {
            **created["message"],
            "content": "hola, che",
            "editedAt": updated["message"]["editedAt"],
            "changeSeq": updated["message"]["changeSeq"],
        }
        assert updated["message"]["editedAt"] is not None

        sender_frames = [sender.receive_json(), sender.receive_json()]
        assert next(f for f in sender_frames if f["type"] == "message.updated") == updated
        ack = next(f for f in sender_frames if f["type"] == "ack")
        assert ack["nonce"] == edit_nonce
        assert ack["messageId"] == created["message"]["id"]
        assert repository.saved[0].content == "hola, che"


def test_editing_someone_elses_message_returns_forbidden() -> None:
    repository = FakeMessageRepository()
    message = stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia")
    repository.seed(message)
    access = FakeChannelAccess(
        channel_access(
            channel_id=CHANNEL_ID,
            permissions=frozenset({"view_channels", "manage_messages"}),
        )
    )
    client = _client(repository, access)
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token("mateo"))) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "message.edit",
                "messageId": str(message.id),
                "content": "trucho",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()
        assert error["code"] == "forbidden"
        assert error["nonce"] == nonce
        assert repository.saved[0].content == "hola"


def test_editing_with_empty_content_returns_invalid_payload() -> None:
    repository = FakeMessageRepository()
    message = stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia")
    repository.seed(message)
    client = _client(repository, FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))
    nonce = str(uuid4())

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        socket.receive_json()
        socket.send_json(
            {"type": "message.edit", "messageId": str(message.id), "content": " ", "nonce": nonce}
        )
        error = socket.receive_json()
        assert error["code"] == "invalid_payload"
        assert error["nonce"] == nonce


class _FakeSocket:
    def __init__(self) -> None:
        self.closed = False
        self.code: int | None = None

    async def close(self, code: int, reason: str) -> None:
        self.closed = True
        self.code = code


@pytest.mark.asyncio
async def test_expiry_task_closes_an_already_expired_token() -> None:
    socket = _FakeSocket()

    await _close_on_expiry(socket, datetime.now(UTC) - timedelta(seconds=1))

    assert socket.closed is True
    assert socket.code == TOKEN_CLOSE_CODE


def _send(socket, content: str = "hola", channel_id: UUID = CHANNEL_ID) -> str:
    nonce = str(uuid4())
    socket.send_json(
        {"type": "message.send", "channelId": str(channel_id), "content": content, "nonce": nonce}
    )
    return nonce


def test_watching_connections_receive_channel_activity_instead_of_the_message() -> None:
    server_id = uuid4()
    access = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID),
        visible=[VisibleChannel(channel_id=CHANNEL_ID, server_id=server_id)],
    )
    client = _client(FakeMessageRepository(), access)

    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as watcher,
    ):
        sender.receive_json()
        watcher.receive_json()
        # El ping asegura que la conexión ya resolvió sus canales observados.
        watcher.send_json({"type": "ping"})
        assert watcher.receive_json() == {"type": "pong"}

        _send(sender)
        assert sender.receive_json()["type"] == "ack"

        assert watcher.receive_json() == {
            "type": "channel.activity",
            "channelId": str(CHANNEL_ID),
            "serverId": str(server_id),
            "seq": 1,
        }


def test_the_author_does_not_receive_activity_for_their_own_message() -> None:
    access = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID),
        visible=[VisibleChannel(channel_id=CHANNEL_ID, server_id=uuid4())],
    )
    client = _client(FakeMessageRepository(), access)

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        socket.receive_json()
        nonce = _send(socket)

        ack = socket.receive_json()
        assert ack["type"] == "ack"
        assert ack["nonce"] == nonce
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_watch_refresh_reloads_the_watched_channels() -> None:
    server_id = uuid4()
    visible: list[VisibleChannel] = []
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID), visible=visible)
    client = _client(FakeMessageRepository(), access)

    with (
        client.websocket_connect(_url(access_token("lucia"))) as sender,
        client.websocket_connect(_url(access_token("mateo"))) as watcher,
    ):
        sender.receive_json()
        watcher.receive_json()
        visible.append(VisibleChannel(channel_id=CHANNEL_ID, server_id=server_id))
        access._visible = visible
        watcher.send_json({"type": "watch.refresh"})
        watcher.send_json({"type": "ping"})
        assert watcher.receive_json() == {"type": "pong"}

        _send(sender)

        assert watcher.receive_json()["type"] == "channel.activity"
    assert access.visible_calls == ["lucia", "mateo", "mateo"]


def test_an_unavailable_server_service_keeps_the_connection_without_activity() -> None:
    access = FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID),
        visible=ChannelAccessUnavailableError("sin server-service"),
    )
    client = _client(FakeMessageRepository(), access)

    with client.websocket_connect(_url(access_token("lucia"))) as socket:
        assert socket.receive_json()["type"] == "ready"
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_subscribe_creates_the_channel_binding() -> None:
    bindings = FakeChannelBindings()
    client = _client(
        FakeMessageRepository(),
        FakeChannelAccess(channel_access()),
        bindings=bindings,
    )

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        assert socket.receive_json()["type"] == "subscribed"

    assert (CHANNEL_ID, "subscription") in bindings.acquired


def test_unsubscribe_releases_the_channel_binding() -> None:
    bindings = FakeChannelBindings()
    client = _client(
        FakeMessageRepository(),
        FakeChannelAccess(channel_access()),
        bindings=bindings,
    )

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        assert socket.receive_json()["type"] == "subscribed"

        socket.send_json({"type": "unsubscribe", "channelId": str(CHANNEL_ID)})
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}

    assert (CHANNEL_ID, "subscription") in bindings.released


def test_disconnect_releases_subscriptions_and_watched_channels() -> None:
    bindings = FakeChannelBindings()
    access = FakeChannelAccess(
        channel_access(),
        visible=[VisibleChannel(channel_id=CHANNEL_ID, server_id=uuid4())],
    )
    client = _client(FakeMessageRepository(), access, bindings=bindings)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)
        assert socket.receive_json()["type"] == "subscribed"

    assert (CHANNEL_ID, "subscription") in bindings.released
    assert (CHANNEL_ID, "watch") in bindings.released


def test_watch_refresh_adds_and_removes_channel_bindings() -> None:
    server_id = uuid4()
    visible: list[VisibleChannel] = []
    bindings = FakeChannelBindings()
    access = FakeChannelAccess(channel_access(), visible=visible)
    client = _client(FakeMessageRepository(), access, bindings=bindings)

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()

        visible.append(VisibleChannel(channel_id=CHANNEL_ID, server_id=server_id))
        socket.send_json({"type": "watch.refresh"})
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}
        assert (CHANNEL_ID, "watch") in bindings.acquired

        visible.clear()
        socket.send_json({"type": "watch.refresh"})
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}
        assert (CHANNEL_ID, "watch") in bindings.released


def test_a_binding_failure_rejects_the_subscription() -> None:
    bindings = FakeChannelBindings(fail_acquire=ChannelBindingError("sin rabbit"))
    client = _client(
        FakeMessageRepository(),
        FakeChannelAccess(channel_access()),
        bindings=bindings,
    )

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket)

        error = socket.receive_json()
        assert error["type"] == "error"
        assert error["code"] == "internal_error"

        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


class _FailingSecondDeltaRepository(FakeMessageRepository):
    def __init__(self) -> None:
        super().__init__()
        self.delta_calls = 0

    async def list_by_scope(self, *args: object, **kwargs: object) -> list[Message]:
        self.delta_calls += 1
        if self.delta_calls > 1:
            raise MessagePersistenceError("db down")
        return await super().list_by_scope(*args, **kwargs)  # type: ignore[arg-type]


def test_a_failed_duplicate_subscribe_keeps_the_existing_subscription() -> None:
    repository = _FailingSecondDeltaRepository()
    client = _client(repository, FakeChannelAccess(channel_access()))

    with client.websocket_connect(_url(access_token())) as socket:
        socket.receive_json()
        _subscribe(socket, after_seq=0)
        assert socket.receive_json()["type"] == "subscribed"

        _subscribe(socket, after_seq=0)
        assert socket.receive_json()["code"] == "internal_error"

        nonce = _send(socket)
        assert socket.receive_json()["type"] == "message.created"
        ack = socket.receive_json()
        assert ack["type"] == "ack"
        assert ack["nonce"] == nonce


def test_a_watch_binding_failure_keeps_the_connection_alive() -> None:
    bindings = FakeChannelBindings(fail_acquire=ChannelBindingError("sin rabbit"))
    access = FakeChannelAccess(
        channel_access(),
        visible=[VisibleChannel(channel_id=CHANNEL_ID, server_id=uuid4())],
    )
    client = _client(FakeMessageRepository(), access, bindings=bindings)

    with client.websocket_connect(_url(access_token())) as socket:
        assert socket.receive_json()["type"] == "ready"
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}

    assert bindings.acquired == []
