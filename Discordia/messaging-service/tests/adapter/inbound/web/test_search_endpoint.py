from datetime import UTC, datetime
from uuid import UUID

import pytest
from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.adapter.inbound.web.problem_details import register_problem_details
from app.adapter.inbound.web.search import search_router
from app.application.model.read_state import VisibleChannel
from tests.support import (
    FakeChannelAccess,
    FakeMessageRepository,
    access_token,
    channel_access,
    messaging_dependencies,
    stored_message,
)

SERVER_ID = UUID("00000000-0000-0000-0000-000000000300")
CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")
OTHER_CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f61")
PATH = "/api/v1/channels/search"


def _client(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
) -> TestClient:
    dependencies = messaging_dependencies(repository, access)
    app = FastAPI()
    register_problem_details(app)
    app.include_router(search_router(lambda: dependencies))
    return TestClient(app)


def _access() -> FakeChannelAccess:
    return FakeChannelAccess(
        channel_access(),
        visible=[
            VisibleChannel(channel_id=CHANNEL_ID, server_id=SERVER_ID),
            VisibleChannel(channel_id=OTHER_CHANNEL_ID, server_id=SERVER_ID),
        ],
    )


def _repository() -> FakeMessageRepository:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, author="mateo", content="Hola mundo"),
        stored_message(seq=2, channel_id=OTHER_CHANNEL_ID, author="lucia", content="hola meme"),
        stored_message(
            seq=3,
            channel_id=CHANNEL_ID,
            author="mateo",
            content="hola borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    return repository


def _authorization(username: str = "lucia") -> dict[str, str]:
    return {"Authorization": f"Bearer {access_token(username)}"}


def test_returns_matching_messages_from_the_server_channels() -> None:
    client = _client(_repository(), _access())

    response = client.get(
        PATH,
        params={"serverId": str(SERVER_ID), "q": "HOLA"},
        headers=_authorization(),
    )

    assert response.status_code == 200
    body = response.json()
    assert body["total"] == 2
    assert [item["seq"] for item in body["items"]] == [2, 1]
    assert body["items"][0]["channelId"] == str(OTHER_CHANNEL_ID)
    assert body["items"][0]["author"] == "lucia"
    assert body["items"][0]["createdAt"].endswith("Z")


def test_filters_by_author() -> None:
    client = _client(_repository(), _access())

    response = client.get(
        PATH,
        params={"serverId": str(SERVER_ID), "q": "hola", "author": "mateo"},
        headers=_authorization(),
    )

    assert response.status_code == 200
    body = response.json()
    assert body["total"] == 1
    assert [item["seq"] for item in body["items"]] == [1]


def test_returns_an_empty_list_when_there_are_no_results() -> None:
    client = _client(_repository(), _access())

    response = client.get(
        PATH,
        params={"serverId": str(SERVER_ID), "q": "inexistente"},
        headers=_authorization(),
    )

    assert response.status_code == 200
    assert response.json() == {"items": [], "total": 0}


def test_requires_a_bearer_token() -> None:
    client = _client(_repository(), _access())

    response = client.get(PATH, params={"serverId": str(SERVER_ID), "q": "hola"})

    assert response.status_code == 401
    assert response.headers["content-type"].startswith("application/problem+json")
    assert response.json()["type"].endswith("/unauthorized")


@pytest.mark.parametrize(
    "params",
    [
        {"q": "hola"},
        {"serverId": "not-a-uuid", "q": "hola"},
        {"serverId": str(SERVER_ID)},
        {"serverId": str(SERVER_ID), "q": "   "},
        {"serverId": str(SERVER_ID), "q": "hola", "limit": 0},
        {"serverId": str(SERVER_ID), "q": "hola", "limit": 51},
        {"serverId": str(SERVER_ID), "q": "hola", "offset": -1},
    ],
)
def test_returns_422_for_invalid_query_parameters(params: dict[str, object]) -> None:
    client = _client(_repository(), _access())

    response = client.get(PATH, params=params, headers=_authorization())

    assert response.status_code == 422
    assert response.headers["content-type"].startswith("application/problem+json")
    assert response.json()["type"].endswith("/invalid_payload")
