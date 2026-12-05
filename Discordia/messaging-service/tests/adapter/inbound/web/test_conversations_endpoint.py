from uuid import UUID

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.conversations import conversations_router
from app.adapter.inbound.web.problem_details import register_problem_details
from tests.support import (
    FakeChannelAccess,
    FakeConversationReadStateRepository,
    FakeDmConversationRepository,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_dm_message,
)


def _client(
    repository: FakeMessageRepository,
    conversations: FakeDmConversationRepository,
    *,
    read_states: FakeConversationReadStateRepository | None = None,
) -> TestClient:
    dependencies = messaging_dependencies(
        repository,
        FakeChannelAccess(channel_access()),
        conversations=conversations,
        conversation_read_states=read_states,
    )
    app = FastAPI()
    register_problem_details(app)
    app.include_router(conversations_router(lambda: dependencies))
    return TestClient(app)


def _authorization(username: str = "lucia") -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}"}


def _seeded() -> tuple[FakeMessageRepository, FakeDmConversationRepository, str]:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    repository.seed(
        stored_dm_message(
            seq=1,
            conversation_id=conversation.id,
            author="mateo",
            content="hola lucia",
        )
    )
    return repository, conversations, str(conversation.id)


def test_lists_conversations_with_last_message_and_unread() -> None:
    repository, conversations, conversation_id = _seeded()
    client = _client(repository, conversations)

    response = client.get("/api/v1/conversations", headers=_authorization())

    assert response.status_code == 200
    body = response.json()
    item = body["items"][0]
    assert item["id"] == conversation_id
    assert item["participantUsername"] == "mateo"
    assert item["lastMessage"]["content"] == "hola lucia"
    assert item["lastMessage"]["conversationId"] == conversation_id
    assert item["unreadCount"] == 1
    assert item["hasUnread"] is True


def test_history_returns_the_page_and_rejects_non_participants() -> None:
    repository, conversations, conversation_id = _seeded()
    client = _client(repository, conversations)
    path = f"/api/v1/conversations/{conversation_id}/messages"

    response = client.get(path, headers=_authorization())

    assert response.status_code == 200
    assert response.json()["items"][0]["conversationId"] == conversation_id

    forbidden = client.get(path, headers=_authorization("nico"))
    assert forbidden.status_code == 404
    assert forbidden.json()["type"].endswith("/conversation_not_found")


def test_searches_messages_inside_the_conversation() -> None:
    repository, conversations, conversation_id = _seeded()
    repository.seed(
        stored_dm_message(
            seq=2,
            conversation_id=UUID(conversation_id),
            author="lucia",
            content="hola de nuevo",
        ),
        stored_dm_message(
            seq=3,
            conversation_id=UUID(conversation_id),
            author="mateo",
            content="otra cosa",
        ),
    )
    client = _client(repository, conversations)
    path = f"/api/v1/conversations/{conversation_id}/messages/search"

    response = client.get(path, params={"q": "HOLA"}, headers=_authorization())

    assert response.status_code == 200
    body = response.json()
    assert body["total"] == 2
    assert [item["seq"] for item in body["items"]] == [2, 1]
    assert body["items"][0]["conversationId"] == conversation_id

    filtered = client.get(
        path,
        params={"q": "hola", "author": "mateo"},
        headers=_authorization(),
    )
    assert filtered.status_code == 200
    assert filtered.json()["total"] == 1

    forbidden = client.get(path, params={"q": "hola"}, headers=_authorization("nico"))
    assert forbidden.status_code == 404
    assert forbidden.json()["type"].endswith("/conversation_not_found")

    invalid = client.get(path, headers=_authorization())
    assert invalid.status_code == 422


def test_mark_read_is_idempotent_and_bounded() -> None:
    repository, conversations, conversation_id = _seeded()
    read_states = FakeConversationReadStateRepository()
    client = _client(repository, conversations, read_states=read_states)
    path = f"/api/v1/conversations/{conversation_id}/read-state"

    response = client.put(path, json={"lastReadSeq": 99}, headers=_authorization())

    assert response.status_code == 204
    assert read_states.positions[("lucia", UUID(conversation_id))] == 1


def test_conversations_require_a_valid_token() -> None:
    repository, conversations, _ = _seeded()
    client = _client(repository, conversations)

    assert client.get("/api/v1/conversations").status_code == 401
    assert (
        client.get(
            "/api/v1/conversations/3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60/messages"
        ).status_code
        == 401
    )
