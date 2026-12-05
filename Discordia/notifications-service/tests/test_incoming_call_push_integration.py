import asyncio
import os
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from faststream.rabbit import Channel, ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from sqlalchemy import text

from app.adapter.inbound.messaging import incoming_call
from app.adapter.inbound.messaging.incoming_call import IncomingCallConsumer
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.push_installation_repository import (
    LinkedInstallationScope,
    PushTransportRegistration,
)
from app.application.service.incoming_call_push import SendIncomingCallPush
from app.application.service.push_installations import PushInstallations


async def test_voice_event_delivers_once_to_the_eligible_destination(
    postgres_sessions, monkeypatch
):
    broker_url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not broker_url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required for the incoming call integration")

    now = datetime.now(UTC)
    registrations = PushInstallations(
        SqlAlchemyPushInstallationRepository(postgres_sessions),
        "test",
        timedelta(days=1),
        clock=lambda: now,
    )
    for name, token in [("reader", "active"), ("reader", "revoked"), ("alice", "caller")]:
        session_id = uuid4()
        await registrations.register(
            uuid4(), name, session_id, "android", f"ExpoPushToken[{token}]", None
        )
        if token == "revoked":
            await registrations.revoke_session(session_id, now)
    paused, paused_session = uuid4(), uuid4()
    version = await registrations.register(
        paused, "reader", paused_session, "android", "ExpoPushToken[paused]", None
    )
    await registrations.set_paused(paused, "reader", paused_session, version, True)

    sender = AsyncMock()
    store = SqlAlchemyChatPushStore(postgres_sessions)
    worker = SendIncomingCallPush(store, sender, "test", clock=lambda: now)
    processed = asyncio.Queue()
    execute = worker.execute

    async def observe(call):
        await execute(call)
        processed.put_nowait(call.call_id)

    monkeypatch.setattr(worker, "execute", observe)
    event_id = uuid4()
    deadline = now + timedelta(seconds=30)
    body = {
        "eventId": str(event_id),
        "source": "voice",
        "type": "call-ringing",
        "version": 1,
        "payload": {
            "callId": str(event_id),
            "caller": "alice",
            "recipient": "reader",
            "video": True,
            "occurredAt": now.isoformat(),
            "expiresAt": deadline.isoformat(),
        },
    }
    name = f"test.voice.call.{event_id}"
    monkeypatch.setattr(
        incoming_call,
        "QUEUE",
        RabbitQueue(name, routing_key=incoming_call.ROUTING_KEY, durable=True),
    )
    exchange = RabbitExchange(name, type=ExchangeType.TOPIC, durable=True)
    async with RabbitBroker(
        broker_url,
        default_channel=Channel(prefetch_count=4, publisher_confirms=True),
    ) as broker:
        IncomingCallConsumer(lambda: worker).register(broker, exchange.name)
        await broker.start()
        for _ in range(2):
            await broker.publish(body, exchange=exchange, routing_key=incoming_call.ROUTING_KEY)
        async with asyncio.timeout(5):
            assert await processed.get() == event_id
            assert await processed.get() == event_id

    sender.send.assert_awaited_once()
    provider, token, push = sender.send.await_args.args
    assert (provider, token, push) == (
        "expo",
        "ExpoPushToken[active]",
        IncomingCallPush(event_id, "alice", "reader", True, deadline),
    )


async def test_linked_destination_receives_only_for_the_intended_active_account(postgres_sessions):
    now = datetime.now(UTC)
    repository = SqlAlchemyPushInstallationRepository(postgres_sessions)
    async with postgres_sessions.begin() as db:
        await db.execute(text("INSERT INTO push_multicuenta_environments VALUES ('test')"))
    device, gateway = uuid4(), uuid4()
    for name in ("alice", "reader"):
        scope = LinkedInstallationScope("test", device, name, uuid4(), gateway)
        await repository.put_transport(
            PushTransportRegistration(scope, "android", "expo", "ExpoPushToken[linked]", None, now)
        )
        await repository.renew_association(scope, None, now, now + timedelta(days=1))

    call = IncomingCallPush(uuid4(), "alice", "reader", False, now + timedelta(seconds=30))
    store = SqlAlchemyChatPushStore(postgres_sessions)
    (destination,) = await store.call_tokens("test", "reader", now)
    assert destination.recipient_username == "reader"
    results = await asyncio.gather(
        store.claim_call_delivery("test", destination, call, now),
        store.claim_call_delivery("test", destination, call, now),
    )
    assert sorted(results) == [False, True]
    assert not await store.claim_call_delivery("test", destination, call, now)
    (other,) = await store.call_tokens("test", "alice", now)
    assert not await store.claim_call_delivery("test", other, call, now)
