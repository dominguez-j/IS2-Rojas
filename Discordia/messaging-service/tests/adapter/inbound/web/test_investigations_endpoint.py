from uuid import UUID, uuid4

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.investigations import investigations_router
from app.adapter.inbound.web.problem_details import register_problem_details
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_dm_message,
    stored_message,
)

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
PATH = "/api/v1/admin/messages/activity"


def _client(repository: FakeMessageRepository) -> TestClient:
    dependencies = messaging_dependencies(repository, FakeChannelAccess(channel_access()))
    app = FastAPI()
    register_problem_details(app)
    app.include_router(investigations_router(lambda: dependencies))
    return TestClient(app)


def _authorization(*, roles: list[str]) -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(roles=roles)}"}


def test_staff_can_summarize_user_channel_activity_without_content_or_dms() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, author="lucia", content="privado"),
        stored_message(seq=2, channel_id=uuid4(), author="otro"),
        stored_dm_message(seq=3, conversation_id=uuid4(), author="lucia"),
    )
    client = _client(repository)

    response = client.get(
        PATH,
        params={"username": "lucia"},
        headers=_authorization(roles=["STAFF"]),
    )

    assert response.status_code == 200
    assert response.json()["totalMessages"] == 1
    assert response.json()["recent"][0]["channelId"] == str(CHANNEL_ID)
    assert "content" not in response.json()["recent"][0]


def test_non_staff_cannot_read_activity() -> None:
    response = _client(FakeMessageRepository()).get(
        PATH,
        params={"username": "lucia"},
        headers=_authorization(roles=["USER"]),
    )

    assert response.status_code == 403


def test_requires_exactly_one_investigation_filter() -> None:
    response = _client(FakeMessageRepository()).get(
        PATH,
        headers=_authorization(roles=["STAFF"]),
    )

    assert response.status_code == 422
