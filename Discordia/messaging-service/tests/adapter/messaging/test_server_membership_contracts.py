from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.adapter.messaging.server_membership_contracts import (
    UserServersMembershipRequest,
    UserServersMembershipResponse,
)
from app.application.model.server_membership import UserServersMembershipQuery

RESPONSE_HEADERS = {
    "source": "server",
    "type": "user-servers-membership-response",
    "version": 1,
}


def test_request_preserves_opaque_context_and_can_identify_another_requester() -> None:
    context = {
        "notificationId": str(uuid4()),
        "notification": {"type": "thumbnail-refresh", "username": "mateo"},
        "nested": [True, None, {"number": 4}],
    }
    query = UserServersMembershipQuery(uuid4(), "mateo", context)
    request = UserServersMembershipRequest.from_query(query, source="another-service")
    encoded = request.model_dump_json(by_alias=True, exclude_none=True)
    restored = UserServersMembershipRequest.model_validate_json(encoded)
    assert restored.event_id == query.request_id
    assert restored.source == "another-service"
    assert restored.payload.context == context
    assert restored.payload.username == "mateo"


@pytest.mark.parametrize("status", ["resolved", "failed"])
def test_response_round_trip_distinguishes_empty_membership_from_failure(status) -> None:
    request_id = uuid4()
    payload = {"username": "mateo", "status": status}
    payload.update(
        {"serverIds": []} if status == "resolved" else {"errorCode": "membership_lookup_failed"}
    )
    response = UserServersMembershipResponse(
        eventId=uuid4(), correlationId=request_id, payload=payload, **RESPONSE_HEADERS
    )
    encoded = response.model_dump(by_alias=True, mode="json", exclude_none=True)
    assert UserServersMembershipResponse.model_validate(encoded) == response
    assert response.correlation_id == request_id
    assert ("serverIds" in encoded["payload"]) == (status == "resolved")


@pytest.mark.parametrize(
    "payload",
    [
        {"username": "mateo", "status": "resolved"},
        {"username": "mateo", "status": "failed"},
        {
            "username": "mateo",
            "status": "failed",
            "errorCode": "membership_lookup_failed",
            "serverIds": [],
        },
        {"username": "mateo", "status": "resolved", "serverIds": ["not-a-uuid"]},
    ],
)
def test_invalid_responses_are_rejected(payload) -> None:
    with pytest.raises(ValidationError):
        UserServersMembershipResponse(
            eventId=uuid4(), correlationId=uuid4(), payload=payload, **RESPONSE_HEADERS
        )


@pytest.mark.parametrize("version", [True, "1", 2])
def test_request_rejects_noninteger_or_unsupported_version(version) -> None:
    with pytest.raises(ValidationError):
        UserServersMembershipRequest(
            eventId=uuid4(),
            source="messaging",
            type="user-servers-membership-request",
            version=version,
            payload={"username": "mateo"},
        )
