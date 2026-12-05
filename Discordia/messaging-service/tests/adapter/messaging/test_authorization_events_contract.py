"""Tests del contrato server.authorization.changed.v1."""

from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.adapter.messaging.authorization_events_contract import AuthorizationChangedEvent


def _payload(**overrides: object) -> dict[str, object]:
    payload: dict[str, object] = {
        "eventId": str(uuid4()),
        "type": "server.authorization.changed",
        "version": 1,
        "occurredAt": "2026-11-11T12:00:00Z",
        "serverId": str(uuid4()),
        "channelIds": [str(uuid4())],
        "usernames": ["lucia"],
        "reason": "role_updated",
    }
    payload.update(overrides)
    return payload


def test_accepts_a_complete_event() -> None:
    event = AuthorizationChangedEvent.model_validate(_payload())

    assert event.type == "server.authorization.changed"
    assert event.version == 1
    assert len(event.channel_ids) == 1
    assert event.usernames == ["lucia"]
    assert event.reason == "role_updated"


def test_defaults_both_lists_to_empty() -> None:
    payload = _payload()
    payload.pop("channelIds")
    payload.pop("usernames")

    event = AuthorizationChangedEvent.model_validate(payload)

    assert event.channel_ids == []
    assert event.usernames == []


@pytest.mark.parametrize(
    "overrides",
    [
        {"type": "channel.deleted"},
        {"version": 2},
        {"version": "1"},
        {"reason": ""},
        {"channelIds": "no-es-una-lista"},
        {"usernames": ["LUCIA"]},
        {"extra": "no-permitido"},
    ],
)
def test_rejects_invalid_payloads(overrides: dict[str, object]) -> None:
    with pytest.raises(ValidationError):
        AuthorizationChangedEvent.model_validate(_payload(**overrides))


def test_rejects_duplicate_channels_or_users() -> None:
    channel_id = str(uuid4())

    with pytest.raises(ValidationError):
        AuthorizationChangedEvent.model_validate(_payload(channelIds=[channel_id, channel_id]))

    with pytest.raises(ValidationError):
        AuthorizationChangedEvent.model_validate(_payload(usernames=["lucia", "lucia"]))
