import asyncio
import json
from uuid import UUID, uuid4

from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from websockets.asyncio.client import connect

from app.core.config import Settings
from tests.integration.conftest import NotificationStack
from tests.integration.server_service_stub import CHANNEL_ID, SERVER_ID
from tests.integration.test_notification_websocket import websocket_url


async def test_message_creation_publishes_push_to_lavinmq(chat_push_stack: NotificationStack):
    ws_url = websocket_url(chat_push_stack.websockets[0], "push-author", Settings(_env_file=None))
    exchange = RabbitExchange(
        "notifications.message.created.v1", type=ExchangeType.TOPIC, durable=True
    )
    dm_key = "message.notification.dm.YW5hLmxvcGV6.v1"
    channel_key = f"message.notification.server.{SERVER_ID}.canal.{CHANNEL_ID}.v1"
    async with RabbitBroker(chat_push_stack.amqp) as broker, connect(ws_url) as socket:
        topic = await broker.declare_exchange(exchange)
        witness = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        await witness.bind(topic, dm_key)
        await witness.bind(topic, channel_key)
        assert json.loads(await asyncio.wait_for(socket.recv(), timeout=5))["type"] == "ready"

        for scope, expected_key, frame, expected_fields in [
            (
                "dm",
                dm_key,
                {"type": "dm.send", "recipientUsername": "ana.lopez"},
                {"recipientUsername": "ana.lopez"},
            ),
            (
                "channel",
                channel_key,
                {"type": "message.send", "channelId": CHANNEL_ID},
                {"serverId": SERVER_ID, "channelId": CHANNEL_ID},
            ),
        ]:
            nonce = str(uuid4())
            command = {**frame, "content": "🙂" * 41, "nonce": nonce}
            for replay in (False, True):
                await socket.send(json.dumps(command))
                async with asyncio.timeout(5):
                    while True:
                        ack = json.loads(await socket.recv())
                        if ack.get("nonce") == nonce and ack["type"] in {"ack", "error"}:
                            assert ack["type"] == "ack", ack
                            break
                if replay:
                    continue
                delivery = await witness.get(timeout=5)
                assert delivery is not None
                assert delivery.routing_key == expected_key
                payload = json.loads(delivery.body)
                UUID(payload["eventId"])
                assert payload["messageId"] == ack["messageId"]
                assert payload["scope"] == scope
                assert payload["authorUsername"] == "push-author"
                assert payload["contentSlice"] == "🙂" * 40
                for field, value in expected_fields.items():
                    assert payload[field] == value
                if scope == "dm":
                    assert payload["conversationId"] == ack["conversationId"]
                await delivery.ack()

        assert await witness.get(timeout=2, fail=False) is None
