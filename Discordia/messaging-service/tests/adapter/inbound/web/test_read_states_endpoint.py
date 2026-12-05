from uuid import UUID

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.problem_details import register_problem_details
from app.adapter.inbound.web.read_states import read_states_router
from app.application.errors import ChannelAccessUnavailableError
from app.application.model.mentions import MentionToken
from app.application.model.read_state import VisibleChannel
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    FakeReadStateRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_message,
)

SERVER_ID = UUID("00000000-0000-0000-0000-000000000300")
CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
LIST_PATH = "/api/v1/channels/read-states"
MARK_PATH = f"/api/v1/channels/{CHANNEL_ID}/read-state"
MARK_SERVER_PATH = f"{LIST_PATH}?serverId={SERVER_ID}"


def _client(
    access: FakeChannelAccess,
    *,
    repository: FakeMessageRepository | None = None,
    read_states: FakeReadStateRepository | None = None,
) -> TestClient:
    dependencies = messaging_dependencies(
        repository or FakeMessageRepository(), access, read_states=read_states
    )
    app = FastAPI()
    register_problem_details(app)
    app.include_router(read_states_router(lambda: dependencies))
    return TestClient(app)


def _authorization(username: str = "lucia") -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}"}


def _visible_access() -> FakeChannelAccess:
    return FakeChannelAccess(
        channel_access(channel_id=CHANNEL_ID),
        visible=[VisibleChannel(channel_id=CHANNEL_ID, server_id=SERVER_ID)],
    )


def test_lists_the_read_state_of_every_visible_channel() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=7, channel_id=CHANNEL_ID, author="mateo"))

    response = _client(_visible_access(), repository=repository).get(
        LIST_PATH, headers=_authorization()
    )

    assert response.status_code == 200
    assert response.json() == {
        "items": [
            {
                "channelId": str(CHANNEL_ID),
                "serverId": str(SERVER_ID),
                "lastSeq": 7,
                "lastReadSeq": 0,
                "hasUnread": True,
                "hasMention": False,
                "mentionCount": 0,
            }
        ]
    }


def test_listing_requires_a_valid_token() -> None:
    response = _client(_visible_access()).get(LIST_PATH)

    assert response.status_code == 401
    assert response.json()["status"] == 401


def test_listing_reports_an_unavailable_server_service_as_internal_error() -> None:
    access = FakeChannelAccess(
        channel_access(), visible=ChannelAccessUnavailableError("sin server-service")
    )

    response = _client(access).get(LIST_PATH, headers=_authorization())

    assert response.status_code == 500


def test_marking_read_clears_the_unread_indicator() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=7, channel_id=CHANNEL_ID, author="mateo"))
    read_states = FakeReadStateRepository()
    client = _client(_visible_access(), repository=repository, read_states=read_states)

    response = client.put(MARK_PATH, json={"lastReadSeq": 7}, headers=_authorization())

    assert response.status_code == 204
    listed = client.get(LIST_PATH, headers=_authorization()).json()
    assert listed["items"][0]["hasUnread"] is False


def test_marking_read_requires_a_valid_token() -> None:
    response = _client(_visible_access()).put(MARK_PATH, json={"lastReadSeq": 1})

    assert response.status_code == 401


def test_marking_read_without_view_permission_is_forbidden() -> None:
    access = FakeChannelAccess(channel_access(channel_id=CHANNEL_ID, permissions=frozenset()))

    response = _client(access).put(MARK_PATH, json={"lastReadSeq": 1}, headers=_authorization())

    assert response.status_code == 403


def test_marking_read_rejects_an_invalid_body() -> None:
    client = _client(_visible_access())

    for body in ({"lastReadSeq": -1}, {}, {"lastReadSeq": "x"}):
        response = client.put(MARK_PATH, json=body, headers=_authorization())
        assert response.status_code == 422


def test_marking_read_with_a_malformed_body_returns_a_documented_problem() -> None:
    response = _client(_visible_access()).put(
        MARK_PATH,
        content=b"\xff\xfe no es json",
        headers={**_authorization(), "Content-Type": "application/json"},
    )

    assert response.status_code == 400
    assert response.headers["content-type"] == "application/problem+json"
    assert response.json()["type"].endswith("/malformed_body")


def test_marking_a_server_read_clears_its_unread_indicators() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=7, channel_id=CHANNEL_ID, author="mateo"))
    client = _client(_visible_access(), repository=repository)

    response = client.put(MARK_SERVER_PATH, headers=_authorization())

    assert response.status_code == 204
    listed = client.get(LIST_PATH, headers=_authorization()).json()
    assert listed["items"][0]["hasUnread"] is False


def test_marking_a_server_read_requires_a_valid_token() -> None:
    response = _client(_visible_access()).put(MARK_SERVER_PATH)

    assert response.status_code == 401


def test_marking_a_server_read_requires_a_valid_server_id() -> None:
    client = _client(_visible_access())

    for path in (LIST_PATH, f"{LIST_PATH}?serverId=no-es-uuid"):
        response = client.put(path, headers=_authorization())
        assert response.status_code == 422


def test_marking_a_server_read_reports_an_unavailable_server_service_as_internal_error() -> None:
    access = FakeChannelAccess(
        channel_access(), visible=ChannelAccessUnavailableError("sin server-service")
    )

    response = _client(access).put(MARK_SERVER_PATH, headers=_authorization())

    assert response.status_code == 500


def test_reports_the_number_of_unread_mentions_in_a_channel() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(
            seq=7,
            channel_id=CHANNEL_ID,
            author="mateo",
            mentions=(MentionToken(kind="user", target="lucia"),),
            mention_recipients=("lucia",),
        ),
        stored_message(
            seq=8,
            channel_id=CHANNEL_ID,
            author="mateo",
            mentions=(MentionToken(kind="role", target="Moderador"),),
            mention_recipients=("lucia",),
        ),
    )

    response = _client(_visible_access(), repository=repository).get(
        LIST_PATH, headers=_authorization()
    )

    assert response.status_code == 200
    item = response.json()["items"][0]
    assert item["hasMention"] is True
    assert item["mentionCount"] == 2
