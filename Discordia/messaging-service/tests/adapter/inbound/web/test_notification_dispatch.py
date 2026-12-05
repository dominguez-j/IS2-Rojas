import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import MessageEventConsumer
from app.adapter.inbound.messaging.notification_consumer import NotificationConsumer
from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.messaging.notification_contracts import AudienceNotice, SourceNotification
from app.adapter.messaging.notification_registry import (
    NotificationGroup,
    NotificationRegistration,
    NotificationRegistry,
    NotificationRoute,
)
from app.adapter.messaging.topology import message_events_exchange
from app.adapter.outbound.messaging.audience_publisher import RabbitAudiencePublisher
from app.application.model.notification import (
    ChannelAudience,
    ChannelRefreshFrame,
    ServerAudience,
    ThumbnailRefreshFrame,
    UserAudience,
)
from app.application.model.read_state import VisibleChannel
from app.application.service.notifications.command import Notification


@pytest.mark.parametrize(
    ("mode", "expected"),
    [
        ("subscribers", {"subscriber", "both"}),
        ("observers", {"observer"}),
        ("all", {"subscriber", "observer", "both"}),
    ],
)
async def test_channel_notice_selects_its_mode_and_sends_each_socket_once(mode, expected):
    channel, server = uuid4(), uuid4()
    registry = ConnectionRegistry(max_subscriptions=2, bindings=AsyncMock())
    sockets = {name: AsyncMock() for name in ("subscriber", "observer", "both", "neither")}
    for name, socket in sockets.items():
        await registry.add(socket, name, uuid4())

        async def send(payload):
            assert not registry._lock.locked()

        socket.send_json.side_effect = send
    for name in ("subscriber", "both"):
        await registry.subscribe(sockets[name], channel)
    for name in ("observer", "both"):
        await registry.watch(sockets[name], [VisibleChannel(channel, server)])
    await registry.subscribe(sockets["neither"], uuid4())

    broker = RabbitBroker()
    broker.publish = AsyncMock(return_value=True)
    exchange = message_events_exchange("test.audience")
    publisher = RabbitAudiencePublisher(broker, exchange)
    frame = ChannelRefreshFrame(channelId=channel)
    event_id = uuid4()
    assert await publisher.publish_to_channel(channel, event_id, frame, delivery=mode)
    broker.publish.assert_awaited_once()
    envelope = broker.publish.call_args.args[0]
    assert envelope["audience"] == {"type": "channel", "channelId": str(channel), "delivery": mode}
    assert broker.publish.call_args.kwargs["routing_key"] == str(channel)
    message = SimpleNamespace(
        raw_message=SimpleNamespace(routing_key=str(channel)), ack=AsyncMock()
    )
    consumer = MessageEventConsumer(broker, exchange, RabbitQueue("test"), lambda: registry)
    await consumer.process(json.dumps(envelope).encode(), message)
    message.ack.assert_awaited_once()
    for name, socket in sockets.items():
        if name in expected:
            socket.send_json.assert_awaited_once_with(
                {"type": "channel-refresh", "channelId": str(channel)}
            )
        else:
            socket.send_json.assert_not_awaited()


async def test_channel_failure_removes_socket_and_releases_both_binding_references():
    channel, server = uuid4(), uuid4()
    bindings = AsyncMock()
    registry = ConnectionRegistry(max_subscriptions=2, bindings=bindings)
    failed, healthy = AsyncMock(), AsyncMock()
    for socket in (failed, healthy):
        await registry.add(socket, "mateo", uuid4())
        await registry.subscribe(socket, channel)
        await registry.watch(socket, [VisibleChannel(channel, server)])
    failed.send_json.side_effect = RuntimeError("closed")
    audience = ChannelAudience(channelId=channel)
    frame = ChannelRefreshFrame(channelId=channel)

    await registry.deliver_notification(audience, frame)
    assert {call.kwargs["reason"] for call in bindings.release.await_args_list} == {
        "subscription",
        "watch",
    }
    assert bindings.release.await_count == 2
    await registry.deliver_notification(audience, frame)
    failed.send_json.assert_awaited_once()
    assert healthy.send_json.await_count == 2


@pytest.mark.parametrize(
    "variant", ["mode", "route", "frame-channel", "frame-type", "user", "server"]
)
async def test_invalid_channel_notice_is_acknowledged_without_delivery(variant):
    channel = uuid4()
    notice = AudienceNotice(
        eventId=uuid4(),
        audience=ChannelAudience(channelId=channel),
        frame=ChannelRefreshFrame(channelId=channel),
    ).model_dump(by_alias=True, mode="json")
    route = str(channel)
    match variant:
        case "mode":
            notice["audience"]["delivery"] = "unknown"
        case "route":
            route = str(uuid4())
        case "frame-channel":
            notice["frame"]["channelId"] = str(uuid4())
        case "frame-type":
            notice["frame"] = {"type": "thumbnail-refresh", "username": "mateo"}
        case "user":
            notice["audience"] = {"type": "user", "username": "mateo"}
        case "server":
            notice["audience"] = {"type": "server", "serverId": str(uuid4())}
    delivery = AsyncMock()
    broker = RabbitBroker()
    consumer = MessageEventConsumer(
        broker, message_events_exchange("test"), RabbitQueue("q"), lambda: delivery
    )
    message = SimpleNamespace(
        message_id=None, raw_message=SimpleNamespace(routing_key=route), ack=AsyncMock()
    )
    await consumer.process(json.dumps(notice).encode(), message)
    message.ack.assert_awaited_once()
    delivery.deliver_notification.assert_not_awaited()


async def test_source_consumer_preserves_the_handler_delivery_mode():
    channel = uuid4()
    notice = Notification(
        ChannelAudience(channelId=channel, delivery="observers"),
        ChannelRefreshFrame(channelId=channel),
    )
    command = SimpleNamespace(execute=AsyncMock(return_value=[notice]))
    group = NotificationGroup("test", "channels", "test.queue", frozenset({1}))
    route = NotificationRoute("test", "channels", "refresh", 1)
    registry = NotificationRegistry(
        [group], [NotificationRegistration(route, SourceNotification[dict], command)]
    )
    publisher = AsyncMock()
    consumer = NotificationConsumer(registry, publisher)
    message = SimpleNamespace(raw_message=SimpleNamespace(routing_key=route.key), ack=AsyncMock())
    event_id = uuid4()
    await consumer.process(
        group.queue,
        json.dumps(
            {
                "eventId": str(event_id),
                "source": "test",
                "type": "refresh",
                "version": 1,
                "payload": {},
            }
        ).encode(),
        message,
    )
    publisher.publish_to_channel.assert_awaited_once_with(
        channel, event_id, notice.frame, delivery="observers"
    )
    message.ack.assert_awaited_once()


def test_channel_mode_defaults_to_all_and_unknown_mode_is_rejected():
    channel = uuid4()
    assert ChannelAudience(channelId=channel).delivery == "all"
    with pytest.raises(ValidationError):
        ChannelAudience(channelId=channel, delivery="unknown")


async def test_user_and_server_policies_share_dispatch_template():
    registry = ConnectionRegistry(
        max_subscriptions=1, bindings=AsyncMock(), server_watch_bindings=AsyncMock()
    )
    target, other = AsyncMock(), AsyncMock()
    await registry.add(target, "Mateo", uuid4())
    await registry.add(other, "lucia", uuid4())
    frame = ThumbnailRefreshFrame(username="mateo")
    await registry.deliver_notification(UserAudience(username="mateo"), frame)
    target.send_json.assert_awaited_once_with(frame.model_dump())
    other.send_json.assert_not_awaited()
    server = uuid4()
    await registry.set_server_watch(other, server, AsyncMock())
    await registry.deliver_notification(ServerAudience(serverId=server), frame)
    other.send_json.assert_awaited_once_with(frame.model_dump())
    target.send_json.assert_awaited_once()
