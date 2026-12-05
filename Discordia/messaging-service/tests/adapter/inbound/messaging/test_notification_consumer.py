import json
from dataclasses import replace
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue

from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.messaging.notification_contracts import SourceNotification
from app.adapter.messaging.notification_registry import (
    NotificationRegistration,
    NotificationRegistry,
    NotificationRoute,
    build_notification_registry,
)
from app.adapter.messaging.topology import message_events_exchange
from app.adapter.outbound.messaging.audience_publisher import RabbitAudiencePublisher
from app.application.service.notifications.thumbnail import RefreshThumbnail, ThumbnailUpdated

QUEUE = "messaging.realtime.users.profile"
ROUTE = "users.profile.thumbnail-updated.v1"
EVENT_ID = UUID("ce030bdc-1699-4056-927f-2ea74d8e0cbb")
EVENT = {
    "eventId": str(EVENT_ID),
    "source": "users",
    "type": "thumbnail-updated",
    "version": 1,
    "payload": {"username": "mateo"},
}


def delivery(routing_key: str) -> SimpleNamespace:
    return SimpleNamespace(
        raw_message=SimpleNamespace(routing_key=routing_key),
        message_id=str(EVENT_ID),
        ack=AsyncMock(),
    )


@pytest.mark.parametrize("upload_id", [None, "9c7a6b5d-4936-4a28-9e39-0519a6d2b42a"])
async def test_thumbnail_notice_reaches_only_the_owners_sockets(upload_id) -> None:
    broker = RabbitBroker()
    publish = AsyncMock(return_value=True)
    broker.publish = publish
    exchange = message_events_exchange("messaging.events.v2")
    consumer = NotificationConsumer(
        build_notification_registry(), RabbitAudiencePublisher(broker, exchange)
    )
    incoming = delivery(ROUTE)
    event = {**EVENT, "payload": {**EVENT["payload"]}}
    expected = {"type": "thumbnail-refresh", "username": "mateo"}
    if upload_id:
        event["payload"]["uploadId"] = upload_id
        expected["uploadId"] = upload_id
    await consumer.process(QUEUE, json.dumps(event).encode(), incoming)

    incoming.ack.assert_awaited_once()
    publish.assert_awaited_once()
    assert publish.call_args.kwargs["routing_key"] == "dm.user.mateo"
    assert publish.call_args.kwargs["mandatory"] is False
    envelope = publish.call_args.args[0]
    assert envelope["eventId"] == str(EVENT_ID)
    assert envelope["audience"] == {"type": "user", "username": "mateo"}

    registry = ConnectionRegistry(max_subscriptions=1, bindings=AsyncMock())
    first, second, other = AsyncMock(), AsyncMock(), AsyncMock()
    await registry.add(first, "mateo", uuid4())
    await registry.add(second, "mateo", uuid4())
    await registry.add(other, "lucia", uuid4())
    audience_consumer = MessageEventConsumer(
        broker, exchange, RabbitQueue("test"), lambda: registry
    )
    payload = json.dumps(envelope).encode()
    wrong_route = delivery("dm.user.lucia")
    await audience_consumer.process(payload, wrong_route)
    wrong_route.ack.assert_awaited_once()
    first.send_json.assert_not_awaited()

    received = delivery("dm.user.mateo")
    await audience_consumer.process(payload, received)
    received.ack.assert_awaited_once()
    for socket in (first, second):
        socket.send_json.assert_awaited_once_with(expected)
    other.send_json.assert_not_awaited()


@pytest.mark.parametrize(
    ("queue", "route", "body"),
    [
        ("another.queue", ROUTE, EVENT),
        (QUEUE, "users.profile.other.v1", EVENT),
        (QUEUE, ROUTE, {**EVENT, "version": 2}),
        (QUEUE, ROUTE, {**EVENT, "payload": {"username": "invalid user"}}),
        (QUEUE, ROUTE, {**EVENT, "payload": {"username": "mateo", "uploadId": "bad-uuid"}}),
        (QUEUE, ROUTE, {**EVENT, "payload": {"username": "mateo", "uploadId": 123}}),
    ],
)
async def test_invalid_origin_is_acknowledged_without_publishing(queue, route, body) -> None:
    publisher = AsyncMock()
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    incoming = delivery(route)
    await consumer.process(queue, json.dumps(body).encode(), incoming)

    incoming.ack.assert_awaited_once()
    publisher.publish_to_user.assert_not_awaited()


async def test_publish_failure_is_acknowledged() -> None:
    publisher = AsyncMock()
    publisher.publish_to_user.side_effect = RuntimeError("broker unavailable")
    consumer = NotificationConsumer(build_notification_registry(), publisher)
    incoming = delivery(ROUTE)
    await consumer.process(QUEUE, json.dumps(EVENT).encode(), incoming)

    publisher.publish_to_user.assert_awaited_once()
    incoming.ack.assert_awaited_once()


async def test_another_type_in_the_same_group_uses_the_same_consumer() -> None:
    registry = build_notification_registry()
    (group,) = registry.select_groups(["users.profile"])
    route = NotificationRoute("users", "profile", "thumbnail-regenerated", 1)
    registration = NotificationRegistration(
        route, SourceNotification[ThumbnailUpdated], RefreshThumbnail()
    )
    publisher = AsyncMock()
    consumer = NotificationConsumer(NotificationRegistry([group], [registration]), publisher)
    incoming = delivery(route.key)
    await consumer.process(QUEUE, json.dumps({**EVENT, "type": route.type}).encode(), incoming)

    publisher.publish_to_user.assert_awaited_once()
    incoming.ack.assert_awaited_once()


def test_registry_rejects_duplicates_and_routes_without_a_binding() -> None:
    registry = build_notification_registry()
    (group,) = registry.select_groups(["users.profile"])
    entry = registry.resolve(QUEUE, ROUTE)
    assert entry is not None
    assert group.bindings == ("users.profile.*.v1",)

    with pytest.raises(ValueError, match="duplicada"):
        NotificationRegistry([group], [entry, entry])
    with pytest.raises(ValueError, match="sin enlace"):
        NotificationRegistry([replace(group, versions=frozenset({2}))], [entry])
