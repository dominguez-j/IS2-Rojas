import asyncio
import base64
import json
import os
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import http_ece
import pytest
from aiohttp import ClientSession
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec
from faststream.rabbit import RabbitBroker
from httpx import ASGITransport, AsyncClient
from jose import jwt
from sqlalchemy import text

from app.adapter.inbound.messaging.chat_push import ChatPushConsumer, dm_push_key
from app.adapter.inbound.messaging.chat_push_bindings import (
    CHAT_PUSH_EXCHANGE,
    DM_PUSH_QUEUE,
    ChatPushBindings,
)
from app.adapter.inbound.web.push_installations import push_installation_api
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.adapter.outbound.integration.web_push_sender import WebPushSender
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.application.service.chat_push import SendChatPush
from app.application.service.push_installations import PushInstallations

_WNS_ORIGIN = "https://wns2-test1.notify.windows.com"
_SUBJECT = "mailto:ops@example.com"


def _base64url(value: bytes) -> str:
    return base64.urlsafe_b64encode(value).decode().rstrip("=")


@pytest.mark.parametrize("key_format", ["pem", "raw"])
async def test_wns_dm_delivery_encrypts_and_invalidates_only_the_attempted_generation(
    postgres_sessions, monkeypatch, key_format
) -> None:
    broker_url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not broker_url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required for the LavinMQ integration test")

    browser_key = ec.generate_private_key(ec.SECP256R1())
    public_key = browser_key.public_key().public_bytes(
        serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint
    )
    auth_secret = os.urandom(16)
    vapid_key = ec.generate_private_key(ec.SECP256R1())
    if key_format == "pem":
        vapid_secret = vapid_key.private_bytes(
            serialization.Encoding.PEM,
            serialization.PrivateFormat.PKCS8,
            serialization.NoEncryption(),
        ).decode()
    else:
        vapid_secret = _base64url(vapid_key.private_numbers().private_value.to_bytes(32, "big"))

    def subscription(endpoint):
        return {
            "platform": "web",
            "provider": "webpush",
            "token": json.dumps(
                {
                    "endpoint": endpoint,
                    "keys": {"p256dh": _base64url(public_key), "auth": _base64url(auth_secret)},
                }
            ),
        }

    repository = SqlAlchemyPushInstallationRepository(postgres_sessions)
    installations = PushInstallations(
        repository, "test", timedelta(days=15), associations=repository
    )
    async with postgres_sessions.begin() as db:
        await db.execute(text("SELECT push_reset_legacy_and_enable_multicuenta('test')"))
    sid = uuid4()
    principal = {
        "X-Discordia-Username": "alice",
        "X-Discordia-Session-Id": str(sid),
        "X-Discordia-Installation-Id": str(uuid4()),
    }
    path = f"/api/v1/notifications/destinations/{uuid4()}"
    first = f"{_WNS_ORIGIN}/w/?token=synthetic%2Ffirst"
    rotated = f"{_WNS_ORIGIN}/w/?token=synthetic%2Frotated"
    store = SqlAlchemyChatPushStore(postgres_sessions)
    sender = RoutingPushSender({"webpush": WebPushSender(vapid_secret, _SUBJECT)})
    service = SendChatPush(store, sender, "test")
    processed = asyncio.Queue()
    execute = service.execute

    async def record_execution(notification):
        await execute(notification)
        processed.put_nowait(notification.message_id)

    monkeypatch.setattr(service, "execute", record_execution)
    api = push_installation_api(lambda: installations)
    async with (
        AsyncClient(transport=ASGITransport(app=api), base_url="http://ns") as client,
        RabbitBroker(broker_url) as broker,
    ):
        registered = await client.put(path, headers=principal, json=subscription(first))
        assert registered.status_code == 204
        assert (await client.put(f"{path}/association", headers=principal)).status_code == 200
        generation = registered.headers["etag"]
        requests = []

        async def capture_post(_session, endpoint, *, data, headers, timeout):
            requests.append((endpoint, data, headers, timeout))
            if len(requests) == 2:
                replacement = await client.put(
                    path,
                    headers={**principal, "If-Match": generation},
                    json=subscription(rotated),
                )
                assert replacement.status_code == 204
                assert replacement.headers["etag"] != generation
            status = 410 if len(requests) in {2, 3} else 201
            return SimpleNamespace(
                status=status, reason="Synthetic", text=AsyncMock(return_value="")
            )

        monkeypatch.setattr(ClientSession, "post", capture_post)

        async def publish_dm():
            message_id, conversation_id = uuid4(), uuid4()
            await broker.publish(
                {
                    "eventId": str(uuid4()),
                    "messageId": str(message_id),
                    "occurredAt": datetime.now(UTC).isoformat(),
                    "authorUsername": "bruno",
                    "recipientUsername": "alice",
                    "scope": "dm",
                    "conversationId": str(conversation_id),
                    "contentSlice": "vista previa de prueba",
                },
                exchange=CHAT_PUSH_EXCHANGE,
                routing_key=dm_push_key("alice"),
            )
            assert await asyncio.wait_for(processed.get(), timeout=5) == message_id
            return message_id, conversation_id

        ChatPushConsumer(lambda: service).register(broker, DM_PUSH_QUEUE)
        await broker.start()
        await broker.declare_exchange(CHAT_PUSH_EXCHANGE)
        bindings = ChatPushBindings(broker, store, "test")
        try:
            await bindings.reconcile()
            message_id, conversation_id = await publish_dm()
            ((endpoint, encrypted, headers, timeout),) = requests
            assert endpoint == first
            assert timeout == 5
            assert headers["X-WNS-Type"] == "wns/raw"
            assert headers["Content-Type"] == "application/octet-stream"
            assert headers["Content-Encoding"] == "aes128gcm"
            assert headers["TTL"] == "300"
            authorization = headers["Authorization"]
            assert authorization.startswith("vapid t=")
            signature = authorization.removeprefix("vapid t=").split(",", 1)[0]
            assert (
                jwt.decode(
                    signature, vapid_key.public_key(), algorithms=["ES256"], audience=_WNS_ORIGIN
                )["sub"]
                == _SUBJECT
            )
            payload = json.loads(
                http_ece.decrypt(encrypted, private_key=browser_key, auth_secret=auth_secret)
            )
            assert payload == {
                "title": "Discordia",
                "body": "vista previa de prueba",
                "data": {
                    "version": 2,
                    "scope": "dm",
                    "messageId": str(message_id),
                    "notificationGroup": f"dm:{conversation_id}",
                    "conversationId": str(conversation_id),
                    "recipientUsername": "alice",
                    "environment": "test",
                },
            }

            await publish_dm()
            (eligible,) = await store.dm_tokens("test", "alice", "bruno", datetime.now(UTC))
            assert json.loads(eligible.token)["endpoint"] == rotated
            await publish_dm()
            assert [request[0] for request in requests] == [first, first, rotated]
            assert await store.dm_tokens("test", "alice", "bruno", datetime.now(UTC)) == []
        finally:
            await installations.revoke_session(sid, datetime.now(UTC))
            await bindings.reconcile()
