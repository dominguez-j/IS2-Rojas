import asyncio
import json
import os
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import httpx
import pytest
from faststream.rabbit import Channel, ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue
from sqlalchemy import text

from app.adapter.inbound.messaging import expo_receipts as messaging_module
from app.adapter.inbound.messaging.expo_receipts import ExpoReceiptCheck, ExpoReceiptMessaging
from app.adapter.outbound.integration.expo_push_sender import ExpoPushSender
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.expo_receipts import SqlAlchemyExpoReceiptStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.application.model.chat_push import DirectMessagePush
from app.application.service import expo_receipts as work_module
from app.application.service.chat_push import SendChatPush
from app.application.service.expo_receipt_dispatch import ExpoReceiptDispatcher
from app.application.service.expo_receipts import ExpoReceiptWork, new_expo_receipt_task
from app.application.service.push_installations import PushInstallations

NOW = datetime(2026, 12, 2, tzinfo=UTC)


@pytest.fixture
def receipt_broker(monkeypatch):
    url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required for the Expo receipt integration")
    exchange = RabbitExchange(f"test.expo.{uuid4().hex}", type=ExchangeType.DIRECT, durable=True)
    ready = RabbitQueue(f"{exchange.name}.check", routing_key=messaging_module._ROUTE, durable=True)
    waits = {
        delay: RabbitQueue(
            f"{ready.name}.wait.{delay}s",
            durable=True,
            arguments={
                **queue.arguments,
                "x-message-ttl": 300,
                "x-dead-letter-exchange": exchange.name,
            },
        )
        for delay, queue in messaging_module._WAIT_QUEUES.items()
    }
    monkeypatch.setattr(messaging_module, "_EXCHANGE", exchange)
    monkeypatch.setattr(messaging_module, "_QUEUE", ready)
    monkeypatch.setattr(messaging_module, "_WAIT_QUEUES", waits)

    def connect():
        return RabbitBroker(
            url,
            default_channel=Channel(
                prefetch_count=4, publisher_confirms=True, on_return_raises=True
            ),
        )

    return connect


async def receipt_task(sessions):
    async with sessions() as db:
        return (await db.execute(text("SELECT * FROM expo_receipt_tasks"))).mappings().one()


async def test_ttl_delivery_lost_after_confirmation_is_recovered_after_restart(
    postgres_sessions, receipt_broker
):
    now = NOW
    store = SqlAlchemyExpoReceiptStore(postgres_sessions, "test", bindings_changed=Mock())
    chat = SqlAlchemyChatPushStore(postgres_sessions)
    registrations = PushInstallations(
        SqlAlchemyPushInstallationRepository(postgres_sessions),
        "test",
        timedelta(days=2),
        clock=lambda: now,
    )
    await registrations.register(
        uuid4(), "reader", uuid4(), "android", "ExpoPushToken[fixture]", None
    )
    paths = []

    def expo_response(request):
        paths.append(request.url.path.rsplit("/", 1)[-1])
        if paths[-1] == "send":
            return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket"}})
        assert json.loads(request.content) == {"ids": ["ticket"]}
        return httpx.Response(
            200,
            json={
                "data": {"ticket": {"status": "error", "details": {"error": "DeviceNotRegistered"}}}
            },
        )

    async with httpx.AsyncClient(transport=httpx.MockTransport(expo_response)) as http:
        expo = ExpoPushSender(http)
        async with receipt_broker() as broker:
            messaging = ExpoReceiptMessaging(broker, clock=lambda: now)
            await messaging.setup()
            dispatcher = ExpoReceiptDispatcher(store, messaging.publish, clock=lambda: now)
            sender = SendChatPush(
                chat,
                RoutingPushSender({"expo": expo}),
                "test",
                clock=lambda: now,
                receipt_store=store,
                dispatch_receipt=dispatcher.dispatch,
            )
            await sender.execute(DirectMessagePush(uuid4(), uuid4(), "author", "reader", "fixture"))
            task = await receipt_task(postgres_sessions)
            assert task["published_at"] == NOW
            ready = await broker.declare_queue(messaging_module._QUEUE)
            async with asyncio.timeout(8):
                while (lost := await ready.get(fail=False)) is None:
                    await asyncio.sleep(0.025)
            assert lost.headers["x-death"][0]["reason"] == "expired"
            body = bytes(lost.body)
            assert ExpoReceiptCheck.model_validate_json(body).taskId == task["task_id"]
            await lost.ack()  # Simulate loss after publisher confirmation and before a claim.

        assert paths == ["send"]
        now += timedelta(hours=12)
        async with receipt_broker() as broker:
            messaging = ExpoReceiptMessaging(broker, clock=lambda: now)
            worker = ExpoReceiptWork(store, expo, clock=lambda: now)
            dispatcher = ExpoReceiptDispatcher(store, messaging.publish, clock=lambda: now)
            processed = asyncio.Queue()
            execute = worker.execute

            async def observe(task_id, attempt):
                await execute(task_id, attempt)
                processed.put_nowait(attempt)

            worker.execute = observe
            messaging.register(lambda: (worker, dispatcher))
            await broker.start()
            assert await dispatcher.recover()
            assert await asyncio.wait_for(processed.get(), 8) == 1
            assert await chat.dm_tokens("test", "reader", "author", now) == []
            assert (await receipt_task(postgres_sessions))["outcome"] == "device_not_registered"

            await broker.publish(
                body,
                exchange=messaging_module._EXCHANGE,
                routing_key=messaging_module._ROUTE,
                mandatory=True,
                persist=True,
            )
            assert await asyncio.wait_for(processed.get(), 8) == 1
            assert paths == ["send", "getReceipts"]
            assert (await receipt_task(postgres_sessions))["attempts"] == 1


async def test_five_broker_deliveries_exhaust_one_task(
    postgres_sessions, receipt_broker, monkeypatch
):
    now = NOW
    store = SqlAlchemyExpoReceiptStore(postgres_sessions, "test", bindings_changed=Mock())
    task_id = await store.stage(new_expo_receipt_task("ticket", uuid4(), uuid4(), NOW))
    reader = AsyncMock()
    reader.get_receipts.return_value = {}
    logger = Mock()
    monkeypatch.setattr(work_module, "log", logger)
    offsets = []
    finished = asyncio.Event()

    async with receipt_broker() as broker:
        messaging = ExpoReceiptMessaging(broker, clock=lambda: now)
        work = ExpoReceiptWork(store, reader, clock=lambda: now)
        dispatcher = ExpoReceiptDispatcher(store, messaging.publish, clock=lambda: now)
        execute = work.execute

        async def advance_clock(identity, attempt):
            nonlocal now
            now = (await receipt_task(postgres_sessions))["next_attempt_at"]
            offsets.append((now - NOW) / timedelta(minutes=1))
            await execute(identity, attempt)
            if attempt == 5:
                finished.set()

        work.execute = advance_clock
        messaging.register(lambda: (work, dispatcher))
        await broker.start()
        await messaging.setup()
        assert await dispatcher.dispatch(task_id)
        await asyncio.wait_for(finished.wait(), 12)

    task = await receipt_task(postgres_sessions)
    assert offsets == [15, 45, 105, 165, 225]
    assert task["attempts"] == 5 and task["outcome"] == "exhausted"
    assert reader.get_receipts.await_count == 5
    logger.warning.assert_called_once_with(
        "push.expo.receipt_attempts_exhausted",
        task_id=str(task_id),
        attempt=5,
        reason="missing_receipt",
    )
