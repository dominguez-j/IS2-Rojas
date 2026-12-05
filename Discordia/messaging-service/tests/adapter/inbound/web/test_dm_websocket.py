from uuid import uuid4

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.websocket import websocket_router
from app.application.errors import DmBindingError, DmPolicyUnavailableError
from app.application.model.dm_conversation import conversation_id_for
from tests.support import (
    FakeChannelAccess,
    FakeDmConversationRepository,
    FakeDmPolicy,
    FakeDmUserBindings,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
)


def _client(
    repository: FakeMessageRepository,
    *,
    conversations: FakeDmConversationRepository | None = None,
    dm_policy: FakeDmPolicy | None = None,
    dm_bindings: FakeDmUserBindings | None = None,
) -> tuple[TestClient, FakeDmUserBindings]:
    dm_bindings = dm_bindings or FakeDmUserBindings()
    dependencies = messaging_dependencies(
        repository,
        FakeChannelAccess(channel_access()),
        conversations=conversations,
        dm_policy=dm_policy,
        dm_bindings=dm_bindings,
    )
    app = FastAPI()
    app.include_router(websocket_router(lambda: dependencies))
    return TestClient(app), dm_bindings


def _url(username: str) -> str:
    return f"/api/v1/ws?access_token={access_token(username)}"


def _receive_until(socket, expected_type: str) -> dict[str, object]:
    for _ in range(5):
        frame = socket.receive_json()
        if frame["type"] == expected_type:
            return frame
    raise AssertionError(f"No llegó el frame {expected_type}")


def _send_dm(socket, recipient: str, content: str) -> tuple[dict[str, object], dict[str, object]]:
    socket.send_json(
        {
            "type": "dm.send",
            "recipientUsername": recipient,
            "content": content,
            "nonce": str(uuid4()),
        }
    )
    created = _receive_until(socket, "message.created")
    ack = _receive_until(socket, "ack")
    return created, ack


def test_dm_is_delivered_to_both_connected_participants() -> None:
    client, _ = _client(FakeMessageRepository())
    conversation_id = str(conversation_id_for("lucia", "mateo"))

    with (
        client.websocket_connect(_url("lucia")) as sender,
        client.websocket_connect(_url("mateo")) as recipient,
    ):
        assert sender.receive_json()["type"] == "ready"
        assert recipient.receive_json()["type"] == "ready"

        sender.send_json(
            {
                "type": "dm.send",
                "recipientUsername": "Mateo",
                "content": "hola",
                "nonce": str(uuid4()),
            }
        )

        sender_event = _receive_until(sender, "message.created")
        recipient_event = _receive_until(recipient, "message.created")
        ack = _receive_until(sender, "ack")

        assert sender_event["message"]["conversationId"] == conversation_id
        assert "channelId" not in sender_event["message"]
        assert recipient_event["message"]["content"] == "hola"
        assert recipient_event["message"]["author"] == "lucia"
        assert ack["conversationId"] == conversation_id


def test_missing_recipient_receives_recipient_not_found() -> None:
    client, _ = _client(
        FakeMessageRepository(),
        dm_policy=FakeDmPolicy(exists=False),
    )
    nonce = str(uuid4())

    with client.websocket_connect(_url("lucia")) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "dm.send",
                "recipientUsername": "fantasma",
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()

    assert error == {
        "type": "error",
        "code": "recipient_not_found",
        "detail": "El destinatario no existe",
        "nonce": nonce,
    }


def test_blocked_contact_receives_the_protocol_code() -> None:
    client, _ = _client(
        FakeMessageRepository(),
        dm_policy=FakeDmPolicy(blocked=True),
    )
    nonce = str(uuid4())

    with client.websocket_connect(_url("lucia")) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "dm.send",
                "recipientUsername": "mateo",
                "content": "hola",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()

    assert error["type"] == "error"
    assert error["code"] == "blocked"
    assert error["nonce"] == nonce


def test_unavailable_recipient_lookup_returns_internal_error() -> None:
    client, _ = _client(
        FakeMessageRepository(),
        dm_policy=FakeDmPolicy(error=DmPolicyUnavailableError("sin user-service")),
    )

    with client.websocket_connect(_url("lucia")) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "dm.send",
                "recipientUsername": "mateo",
                "content": "hola",
                "nonce": str(uuid4()),
            }
        )
        error = socket.receive_json()

    assert error["code"] == "internal_error"


def test_dm_binding_is_acquired_and_released_with_the_connection() -> None:
    client, dm_bindings = _client(FakeMessageRepository())

    with client.websocket_connect(_url("lucia")) as socket:
        assert socket.receive_json()["type"] == "ready"

    assert dm_bindings.acquired == ["lucia"]
    assert dm_bindings.released == ["lucia"]


def test_a_binding_failure_does_not_close_the_websocket() -> None:
    client, _ = _client(
        FakeMessageRepository(),
        dm_bindings=FakeDmUserBindings(fail_acquire=DmBindingError("sin broker")),
    )

    with client.websocket_connect(_url("lucia")) as socket:
        assert socket.receive_json()["type"] == "ready"
        socket.send_json({"type": "ping"})
        assert socket.receive_json() == {"type": "pong"}


def test_author_edits_a_dm_and_both_participants_receive_the_update() -> None:
    client, _ = _client(FakeMessageRepository())

    with (
        client.websocket_connect(_url("lucia")) as sender,
        client.websocket_connect(_url("mateo")) as recipient,
    ):
        assert sender.receive_json()["type"] == "ready"
        assert recipient.receive_json()["type"] == "ready"
        created, _ = _send_dm(sender, "mateo", "hola")
        _receive_until(recipient, "message.created")
        message_id = created["message"]["id"]
        conversation_id = created["message"]["conversationId"]
        nonce = str(uuid4())

        sender.send_json(
            {
                "type": "dm.edit",
                "messageId": message_id,
                "content": "hola, editado",
                "nonce": nonce,
            }
        )

        sender_update = _receive_until(sender, "message.updated")
        recipient_update = _receive_until(recipient, "message.updated")
        ack = _receive_until(sender, "ack")

        assert sender_update["message"]["conversationId"] == conversation_id
        assert sender_update["message"]["content"] == "hola, editado"
        assert sender_update["message"]["editedAt"] is not None
        assert recipient_update == sender_update
        assert ack["conversationId"] == conversation_id
        assert ack["nonce"] == nonce


def test_author_deletes_a_dm_and_both_participants_receive_the_tombstone() -> None:
    client, _ = _client(FakeMessageRepository())

    with (
        client.websocket_connect(_url("lucia")) as sender,
        client.websocket_connect(_url("mateo")) as recipient,
    ):
        assert sender.receive_json()["type"] == "ready"
        assert recipient.receive_json()["type"] == "ready"
        created, _ = _send_dm(sender, "mateo", "hola")
        _receive_until(recipient, "message.created")
        message_id = created["message"]["id"]
        conversation_id = created["message"]["conversationId"]
        nonce = str(uuid4())

        sender.send_json(
            {
                "type": "dm.delete",
                "messageId": message_id,
                "nonce": nonce,
            }
        )

        sender_delete = _receive_until(sender, "message.deleted")
        recipient_delete = _receive_until(recipient, "message.deleted")
        ack = _receive_until(sender, "ack")

        assert sender_delete == recipient_delete
        assert sender_delete["conversationId"] == conversation_id
        assert "channelId" not in sender_delete
        assert sender_delete["messageId"] == message_id
        assert ack["conversationId"] == conversation_id
        assert ack["nonce"] == nonce


def test_editing_a_missing_dm_returns_an_error_frame() -> None:
    client, _ = _client(FakeMessageRepository())
    nonce = str(uuid4())

    with client.websocket_connect(_url("lucia")) as socket:
        socket.receive_json()
        socket.send_json(
            {
                "type": "dm.edit",
                "messageId": str(uuid4()),
                "content": "no existe",
                "nonce": nonce,
            }
        )
        error = socket.receive_json()

    assert error["type"] == "error"
    assert error["code"] == "not_found"
    assert error["nonce"] == nonce
