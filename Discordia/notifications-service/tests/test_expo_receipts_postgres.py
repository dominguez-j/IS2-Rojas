import asyncio
import json
from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock, Mock
from uuid import uuid4

import httpx
import pytest
from sqlalchemy import text

from app.adapter.inbound.messaging.expo_receipts import ExpoReceiptCheck, ExpoReceiptMessaging
from app.adapter.outbound.integration.expo_push_sender import ExpoPushSender
from app.adapter.outbound.integration.routing_push_sender import RoutingPushSender
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.expo_receipts import SqlAlchemyExpoReceiptStore
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.application.model.chat_push import DirectMessagePush
from app.application.port.outbound.push_installation_repository import (
    LinkedInstallationScope,
    PushTransportRegistration,
)
from app.application.service.chat_push import SendChatPush
from app.application.service.expo_receipt_dispatch import ExpoReceiptDispatcher
from app.application.service.expo_receipts import ExpoReceiptWork, new_expo_receipt_task
from app.application.service.push_installations import PushInstallations

NOW = datetime(2026, 12, 2, tzinfo=UTC)


@pytest.mark.parametrize("linked", [False, True])
@pytest.mark.parametrize(
    ("receipt", "rotate", "eligible"),
    [
        ({"status": "error", "details": {"error": "DeviceNotRegistered"}}, False, False),
        ({"status": "error", "details": {"error": "DeviceNotRegistered"}}, True, True),
        ({"status": "ok"}, False, True),
    ],
)
async def test_accepted_ticket_is_processed_later_without_resending(
    postgres_sessions, receipt, rotate, eligible, linked
):
    now = NOW
    repository = SqlAlchemyPushInstallationRepository(postgres_sessions)
    installations = PushInstallations(repository, "test", timedelta(days=1), clock=lambda: now)
    chat_store = SqlAlchemyChatPushStore(postgres_sessions)
    bindings_changed = Mock()
    receipt_store = SqlAlchemyExpoReceiptStore(
        postgres_sessions, "test", bindings_changed=bindings_changed
    )
    device, session = uuid4(), uuid4()
    scope = LinkedInstallationScope("test", device, "reader", session, uuid4())
    if linked:
        async with postgres_sessions.begin() as db:
            await db.execute(text("INSERT INTO push_multicuenta_environments VALUES ('test')"))

    async def register(token, generation=None):
        if linked:
            return await repository.put_transport(
                PushTransportRegistration(scope, "android", "expo", token, generation, now)
            )
        return await installations.register(device, "reader", session, "android", token, generation)

    generation = await register("ExpoPushToken[old]")
    if linked:
        await repository.renew_association(scope, None, now, now + timedelta(days=1))
    paths = []

    def handle(request):
        paths.append(request.url.path.rsplit("/", 1)[-1])
        if paths[-1] == "send":
            return httpx.Response(200, json={"data": {"status": "ok", "id": "ticket-1"}})
        assert json.loads(request.content) == {"ids": ["ticket-1"]}
        return httpx.Response(200, json={"data": {"ticket-1": receipt}})

    async with httpx.AsyncClient(transport=httpx.MockTransport(handle)) as client:
        expo = ExpoPushSender(client)
        broker = AsyncMock()
        messaging = ExpoReceiptMessaging(broker, clock=lambda: now)
        dispatcher = ExpoReceiptDispatcher(receipt_store, messaging.publish, clock=lambda: now)
        sender = SendChatPush(
            chat_store,
            RoutingPushSender({"expo": expo}),
            "test",
            clock=lambda: now,
            receipt_store=receipt_store,
            dispatch_receipt=dispatcher.dispatch,
        )
        await sender.execute(DirectMessagePush(uuid4(), uuid4(), "author", "reader", "synthetic"))
        async with postgres_sessions() as db:
            task = (await db.execute(text("SELECT * FROM expo_receipt_tasks"))).mappings().one()
        assert task["destination_id"] == device
        assert task["generation"] == generation
        assert task["next_attempt_at"] == NOW + timedelta(minutes=15)
        assert task["expires_at"] == NOW + timedelta(hours=24)
        assert task["published_at"] == NOW
        assert task["attempts"] == 0
        assert task["lease_token"] is None
        (body,) = broker.publish.await_args.args
        assert ExpoReceiptCheck.model_validate_json(body).taskId == task["task_id"]
        assert broker.publish.await_args.kwargs["queue"].endswith(".wait.900s")

        if rotate:
            await register("ExpoPushToken[new]", generation)

        # Construct a new worker as if the sending process restarted.
        work = ExpoReceiptWork(
            SqlAlchemyExpoReceiptStore(
                postgres_sessions, "test", bindings_changed=bindings_changed
            ),
            expo,
            clock=lambda: now,
        )
        await work.execute(task["task_id"], 1)
        assert paths == ["send"]
        now += timedelta(minutes=15)
        first, duplicate = AsyncMock(), AsyncMock()
        await asyncio.gather(
            messaging.process(body, first, lambda: (work, dispatcher)),
            messaging.process(body, duplicate, lambda: (work, dispatcher)),
        )
        first.ack.assert_awaited_once()
        duplicate.ack.assert_awaited_once()
        assert paths == ["send", "getReceipts"]
        broker.publish.assert_awaited_once()
        assert bool(await chat_store.dm_tokens("test", "reader", "author", now)) is eligible
        assert bindings_changed.call_count == (0 if eligible else 1)
        if not eligible:
            await sender.execute(
                DirectMessagePush(uuid4(), uuid4(), "author", "reader", "next message")
            )
            assert paths == ["send", "getReceipts"]


async def test_retry_updates_dispatch_intent_and_never_applies_an_expired_claim(postgres_sessions):
    store = SqlAlchemyExpoReceiptStore(postgres_sessions, "test", bindings_changed=Mock())
    pending = new_expo_receipt_task("ticket", uuid4(), uuid4(), NOW)
    await store.stage(pending)
    await store.stage(pending)
    async with postgres_sessions.begin() as db:
        task_id = (
            await db.scalars(
                text("UPDATE expo_receipt_tasks SET published_at = :now RETURNING task_id"),
                {"now": NOW},
            )
        ).one()

    due = pending.next_attempt_at
    first = await store.claim(task_id, 1, due)
    assert first is not None
    assert await store.reschedule(first, due + timedelta(minutes=30), due)
    assert await store.claim(task_id, 1, due + timedelta(minutes=30)) is None
    assert await store.claim(task_id, 2, due) is None
    async with postgres_sessions() as db:
        assert await db.scalar(text("SELECT published_at FROM expo_receipt_tasks")) is None
    second = await store.claim(task_id, 2, due + timedelta(minutes=30))
    assert second is not None
    assert not await store.finish(first, "device_not_registered", due + timedelta(minutes=30))
    assert not await store.finish(second, "device_not_registered", due + timedelta(minutes=33))
    recovery_time = due + timedelta(minutes=33)
    assert await store.claim(task_id, 2, recovery_time) is None
    third = await store.claim(task_id, 3, recovery_time)
    assert third is not None
    assert third.token != second.token
    assert not await store.finish(second, "device_not_registered", recovery_time)
    assert await store.finish(third, "accepted", recovery_time)


async def test_dispatch_recovery_handles_unpublished_lost_and_abandoned_tasks(postgres_sessions):
    store = SqlAlchemyExpoReceiptStore(postgres_sessions, "test", bindings_changed=Mock())
    pending = await store.stage(new_expo_receipt_task("pending", uuid4(), uuid4(), NOW))
    lost = await store.stage(new_expo_receipt_task("lost", uuid4(), uuid4(), NOW))
    assert pending is not None and lost is not None
    results = await asyncio.gather(
        store.claim_dispatch(lost, NOW, recovery=False),
        store.claim_dispatch(lost, NOW, recovery=False),
    )
    (publication,) = [result for result in results if result is not None]
    await store.confirm_dispatch(publication, NOW)
    await store.release_dispatch(publication)
    due = NOW + timedelta(minutes=15)
    assert await store.recovery_candidates(due, None, 10) == [pending]
    overdue = due + timedelta(minutes=3)
    assert set(await store.recovery_candidates(overdue, None, 10)) == {pending, lost}

    first = await store.claim(lost, 1, overdue)
    assert first is not None
    assert await store.claim_dispatch(lost, overdue, recovery=True) is None
    recovered = await store.claim_dispatch(lost, overdue + timedelta(minutes=3), recovery=True)
    assert recovered is not None and recovered.attempt == 2
    await store.confirm_dispatch(recovered, overdue + timedelta(minutes=3))

    expired = NOW + timedelta(hours=24)
    assert await store.close_unrecoverable(expired) == []
    assert await store.recovery_candidates(expired, None, 10) == []
    assert await store.claim(lost, 2, expired) is None
