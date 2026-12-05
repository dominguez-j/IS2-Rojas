import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitExchange

from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.messaging.notification_registry import build_notification_registry
from app.adapter.messaging.server_membership_contracts import (
    USER_SERVERS_MEMBERSHIP_REQUEST_KEY,
    USER_SERVERS_MEMBERSHIP_RESPONSE_KEY,
    USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE,
)
from app.adapter.outbound.messaging.server_membership_requests import (
    RabbitServerMembershipRequestPublisher,
)
from app.application.model.server_membership import UserServersMembershipQuery


def delivery(route=USER_SERVERS_MEMBERSHIP_RESPONSE_KEY):
    return SimpleNamespace(raw_message=SimpleNamespace(routing_key=route), ack=AsyncMock())


def response():
    return {
        "eventId": str(uuid4()),
        "source": "server",
        "type": "user-servers-membership-response",
        "version": 1,
        "correlationId": str(uuid4()),
        "payload": {
            "username": "mateo",
            "status": "resolved",
            "serverIds": [str(uuid4()), str(uuid4())],
            "context": {
                "eventId": str(uuid4()),
                "frame": {"type": "thumbnail-refresh", "username": "mateo"},
            },
        },
    }


async def process(body, publisher, *, route=USER_SERVERS_MEMBERSHIP_RESPONSE_KEY):
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    message = delivery(route)
    await consumer.process(
        USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE, json.dumps(body).encode(), message
    )
    message.ack.assert_awaited_once()


@pytest.mark.parametrize("with_upload_id", [False, True])
async def test_response_multicasts_with_original_notice_id_despite_one_publish_failure(
    with_upload_id,
):
    body = response()
    if with_upload_id:
        body["payload"]["context"]["frame"]["uploadId"] = str(uuid4())
    publisher = AsyncMock()
    publisher.publish_to_server.side_effect = RuntimeError("unavailable"), True
    await process(body, publisher)

    calls = publisher.publish_to_server.await_args_list
    assert [str(call.args[0]) for call in calls] == body["payload"]["serverIds"]
    for call in calls:
        assert str(call.args[1]) == body["payload"]["context"]["eventId"]
        assert (
            call.args[2].model_dump(by_alias=True, mode="json")
            == body["payload"]["context"]["frame"]
        )
    publisher.publish_to_user.assert_not_awaited()


@pytest.mark.parametrize("variant", ["failed", "empty"])
async def test_failed_or_empty_resolution_does_not_publish(variant):
    body = response()
    if variant == "failed":
        body["payload"].update(status="failed", errorCode="membership_lookup_failed")
        del body["payload"]["serverIds"]
    else:
        body["payload"]["serverIds"] = []
    publisher = AsyncMock()
    await process(body, publisher)
    publisher.publish_to_server.assert_not_awaited()


@pytest.mark.parametrize(
    "variant",
    [
        "wrong-source",
        "wrong-version",
        "wrong-type",
        "duplicate-ids",
        "missing-context",
        "bad-event-id",
        "wrong-user",
        "unknown-frame",
        "channel-in-context",
        "extra-context",
        "invalid-upload-id",
    ],
)
async def test_invalid_resolution_is_discarded(variant):
    body = response()
    payload = body["payload"]
    context = payload["context"]
    match variant:
        case "wrong-source":
            body["source"] = "users"
        case "wrong-version":
            body["version"] = 2
        case "wrong-type":
            body["type"] = "another-response"
        case "duplicate-ids":
            payload["serverIds"] *= 2
        case "missing-context":
            del payload["context"]
        case "bad-event-id":
            context["eventId"] = "invalid"
        case "wrong-user":
            context["frame"]["username"] = "lucia"
        case "unknown-frame":
            context["frame"]["type"] = "invalidate"
        case "channel-in-context":
            context["frame"]["channelId"] = str(uuid4())
        case "invalid-upload-id":
            context["frame"]["uploadId"] = "not-a-uuid"
        case "extra-context":
            context["serverIds"] = [str(uuid4())]
    publisher = AsyncMock()
    await process(body, publisher)
    publisher.publish_to_server.assert_not_awaited()


async def test_wrong_response_routing_key_is_discarded():
    publisher = AsyncMock()
    await process(response(), publisher, route="server.membership.other.v1")
    publisher.publish_to_server.assert_not_awaited()


@pytest.mark.parametrize("owner_publish_fails", [False, True])
@pytest.mark.parametrize("with_upload_id", [False, True])
async def test_owner_notice_is_attempted_before_independent_membership_request(
    owner_publish_fails, with_upload_id
):
    publisher, requests = AsyncMock(), AsyncMock()
    order = []

    async def publish_owner(*args):
        order.append("owner")
        if owner_publish_fails:
            raise RuntimeError("unavailable")
        return True

    async def request(query):
        order.append("request")
        return True

    publisher.publish_to_user.side_effect = publish_owner
    requests.request_memberships.side_effect = request
    consumer = NotificationConsumer(build_notification_registry(requests), publisher)
    event_id = uuid4()
    extra = {"uploadId": str(uuid4())} if with_upload_id else {}
    message = delivery("users.profile.thumbnail-updated.v1")
    await consumer.process(
        "messaging.realtime.users.profile",
        json.dumps(
            {
                "eventId": str(event_id),
                "source": "users",
                "type": "thumbnail-updated",
                "version": 1,
                "payload": {"username": "mateo", **extra},
            }
        ).encode(),
        message,
    )
    assert order == ["owner", "request"]
    query = requests.request_memberships.call_args.args[0]
    assert query.username == "mateo"
    assert query.request_id != event_id
    assert query.context == {
        "eventId": str(event_id),
        "frame": {"type": "thumbnail-refresh", "username": "mateo", **extra},
    }
    message.ack.assert_awaited_once()


async def test_followup_failure_does_not_requeue_or_undo_owner_notice():
    publisher, requests = AsyncMock(), AsyncMock()
    requests.request_memberships.side_effect = RuntimeError("unavailable")
    consumer = NotificationConsumer(build_notification_registry(requests), publisher)
    message = delivery("users.profile.thumbnail-updated.v1")
    await consumer.process(
        "messaging.realtime.users.profile",
        json.dumps(
            {
                "eventId": str(uuid4()),
                "source": "users",
                "type": "thumbnail-updated",
                "version": 1,
                "payload": {"username": "mateo"},
            }
        ).encode(),
        message,
    )
    publisher.publish_to_user.assert_awaited_once()
    message.ack.assert_awaited_once()


@pytest.mark.parametrize("result", [True, False, RuntimeError("unavailable")])
async def test_request_publisher_uses_configured_exchange_and_no_rpc(result):
    broker = RabbitBroker()
    broker.publish = AsyncMock()
    if isinstance(result, Exception):
        broker.publish.side_effect = result
    else:
        broker.publish.return_value = result
    exchange = RabbitExchange("requests.custom")
    query = UserServersMembershipQuery(uuid4(), "mateo", {"test": True})
    publisher = RabbitServerMembershipRequestPublisher(broker, exchange)

    assert await publisher.request_memberships(query) is (result is True)
    call = broker.publish.call_args
    assert call.kwargs["exchange"] == exchange
    assert call.kwargs["routing_key"] == USER_SERVERS_MEMBERSHIP_REQUEST_KEY
    assert call.kwargs["mandatory"] is False
    assert call.kwargs["persist"] is False
    assert "reply_to" not in call.kwargs
    assert call.args[0]["eventId"] == str(query.request_id)
    assert call.args[0]["payload"]["context"] == query.context


def test_membership_group_can_be_selected_independently():
    registry = build_notification_registry()
    (group,) = registry.select_groups(["server.membership"])
    assert group.queue == USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE
    assert group.bindings == ("server.membership.*.v1",)
    assert registry.resolve(group.queue, USER_SERVERS_MEMBERSHIP_RESPONSE_KEY) is not None
