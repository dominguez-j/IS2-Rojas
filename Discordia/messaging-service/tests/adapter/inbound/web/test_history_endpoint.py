from datetime import UTC, datetime
from uuid import UUID

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.history import history_router
from app.adapter.inbound.web.problem_details import register_problem_details
from app.application.errors import ChannelNotFoundError
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
PATH = f"/api/v1/channels/{CHANNEL_ID}/messages"


def _client(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
) -> TestClient:
    dependencies = messaging_dependencies(repository, access)
    app = FastAPI()
    register_problem_details(app)
    app.include_router(history_router(lambda: dependencies))
    return TestClient(app)


def _repository(*, count: int = 5) -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(
        *(stored_message(seq=seq, channel_id=CHANNEL_ID) for seq in range(1, count + 1))
    )
    return repository


def _authorization(username: str = "lucia") -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}"}


def test_returns_the_latest_page_with_cursors() -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH, params={"limit": 2}, headers=_authorization())

    assert response.status_code == 200
    assert response.headers["content-type"].startswith("application/json")
    body = response.json()
    assert [item["seq"] for item in body["items"]] == [4, 5]
    assert body["nextBefore"] == 4
    assert body["nextAfter"] == 5
    assert body["items"][0]["channelId"] == str(CHANNEL_ID)
    assert body["items"][0]["author"] == "lucia"
    assert body["items"][0]["createdAt"].endswith("Z")


def test_pages_backwards_with_before() -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH, params={"before": 5, "limit": 2}, headers=_authorization())

    assert response.status_code == 200
    assert [item["seq"] for item in response.json()["items"]] == [3, 4]


def test_excludes_deleted_messages() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, content="visible"),
        stored_message(
            seq=2,
            channel_id=CHANNEL_ID,
            content="borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    client = _client(repository, FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH, headers=_authorization())

    assert response.status_code == 200
    assert [item["content"] for item in response.json()["items"]] == ["visible"]


def test_requires_a_bearer_token() -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH)

    assert response.status_code == 401
    assert response.headers["content-type"].startswith("application/problem+json")
    body = response.json()
    assert body["status"] == 401
    assert body["type"].endswith("/unauthorized")
    assert body["instance"] == PATH


def test_rejects_an_invalid_token() -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH, headers={"Authorization": "Bearer garbage"})

    assert response.status_code == 401


def test_returns_403_without_view_permission() -> None:
    access = FakeChannelAccess(channel_access(permissions=frozenset({"send_messages"})))
    client = _client(_repository(), access)

    response = client.get(PATH, headers=_authorization())

    assert response.status_code == 403
    body = response.json()
    assert body["status"] == 403
    assert body["type"].endswith("/forbidden")


def test_returns_404_for_a_missing_channel() -> None:
    client = _client(_repository(), FakeChannelAccess(ChannelNotFoundError("nope")))

    response = client.get(PATH, headers=_authorization())

    assert response.status_code == 404
    assert response.json()["type"].endswith("/channel_not_found")


@pytest.mark.parametrize(
    "params",
    [
        {"before": 5, "after": 1},
        {"limit": 0},
        {"limit": 101},
        {"limit": "abc"},
        {"before": 0},
        {"after": -1},
    ],
)
def test_returns_422_for_invalid_query_parameters(params: dict[str, object]) -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get(PATH, params=params, headers=_authorization())

    assert response.status_code == 422
    assert response.headers["content-type"].startswith("application/problem+json")
    assert response.json()["type"].endswith("/invalid_payload")


def test_returns_422_for_an_invalid_channel_id() -> None:
    client = _client(_repository(), FakeChannelAccess(channel_access(channel_id=CHANNEL_ID)))

    response = client.get("/api/v1/channels/not-a-uuid/messages", headers=_authorization())

    assert response.status_code == 422
    assert response.headers["content-type"].startswith("application/problem+json")
    assert response.json()["type"].endswith("/invalid_payload")
