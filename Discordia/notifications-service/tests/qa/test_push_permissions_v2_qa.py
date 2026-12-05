import asyncio
import json
import subprocess
from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from uuid import UUID, uuid4

import httpx
import pytest
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitQueue

from app.adapter.inbound.messaging.chat_push import dm_push_key
from tests.qa.conftest import QaStack
from tests.qa.test_chat_push_qa import fixture_headers, wait_for_binding


def postgres(qa: QaStack, database: str, sql: str) -> str:
    return subprocess.check_output(
        [
            *qa.compose,
            "exec",
            "-T",
            "postgres",
            "psql",
            "-U",
            "discordia",
            "-d",
            database,
            "-At",
            "-v",
            "ON_ERROR_STOP=1",
            "-c",
            sql,
        ],
        env=qa.env,
        text=True,
    ).strip()


def read_ss(qa: QaStack, sql: str) -> str:
    return postgres(qa, "qa_servers", sql)


EVENTS = RabbitExchange("server.events", type=ExchangeType.TOPIC, durable=True)
REQUESTS = RabbitExchange("request-to.server", type=ExchangeType.TOPIC, durable=True)
RESULT_KEY = "notifications.permissions.result.v2"
GENERATION_KEY = "notifications.permissions.generation-response.v2"
CHANGE_KEY = "server.authorization.changed.v2"
ACTIVATE_KEY = "server.permissions.generation-activate.v2"
WAKE_KEY = "server.push-permissions.wake.v2"
SS_QUEUE = RabbitQueue("server.push-permissions.v2", declare=False)


@pytest.fixture
def qa_v2(qa_stack: QaStack) -> QaStack:
    if qa_stack.env.get("QA_PUSH_PERMISSION_V2_ENABLED") != "true":
        pytest.skip("QA_PUSH_PERMISSION_V2_ENABLED=true selects the SS–NS v2 contract")
    return qa_stack


async def wait_for_postgres(
    qa: QaStack, database: str, sql: str, matches: Callable[[str], bool], *, seconds: float = 20
) -> str:
    last = ""
    try:
        async with asyncio.timeout(seconds):
            while True:
                last = await asyncio.to_thread(postgres, qa, database, sql)
                if matches(last):
                    return last
                await asyncio.sleep(0.25)
    except TimeoutError:
        pytest.fail(
            f"PostgreSQL no alcanzó el estado esperado en {database}. Último valor: {last!r}"
        )


async def current_generation(qa: QaStack) -> int:
    value = await wait_for_postgres(
        qa,
        "qa_servers",
        "SELECT generation FROM push_permission_delivery_state WHERE singleton",
        lambda value: value.isdigit() and int(value) >= 2,
        seconds=100,
    )
    return int(value)


async def watch(broker: RabbitBroker, exchange: RabbitExchange, *keys: str):
    queue = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
    declared = await broker.declare_exchange(exchange)
    for key in keys:
        await queue.bind(declared, key)
    return queue


@asynccontextmanager
async def withhold_ss_result(broker: RabbitBroker, key: str) -> AsyncIterator:
    witness = await watch(broker, REQUESTS, key)
    queue = await broker.declare_queue(SS_QUEUE)
    requests = await broker.declare_exchange(REQUESTS)
    # A witness accepts the publication while the normal SS route is disconnected.
    await queue.unbind(requests, key)
    try:
        yield witness
    finally:
        await queue.bind(requests, key)


async def receive_matching(queue, matches: Callable[[dict], bool], seconds: float = 20) -> dict:
    async with asyncio.timeout(seconds):
        while True:
            incoming = await queue.get(fail=False)
            if incoming is not None:
                body = json.loads(incoming.body)
                await incoming.ack()
                if matches(body):
                    return body
            await asyncio.sleep(0.05)


async def wait_until_published(qa: QaStack, event: dict) -> None:
    identifier = UUID(event["eventId"])
    await wait_for_postgres(
        qa,
        "qa_notifications",
        "SELECT published FROM push_permission_outbox"
        f" WHERE environment='qa' AND event_id='{identifier}'",
        lambda value: value == "t",
    )


async def restart_service(qa: QaStack, name: str) -> None:
    await asyncio.to_thread(qa.service, "stop", name)
    await asyncio.to_thread(qa.service, "start", name)
    readiness = "/internal/readyz" if name == "ns" else "/readyz"
    async with asyncio.timeout(80), httpx.AsyncClient(timeout=2) as client:
        while True:
            try:
                if (await client.get(qa.endpoints[name] + readiness)).is_success:
                    return
            except httpx.RequestError:
                pass
            await asyncio.sleep(0.5)


async def create_server(qa: QaStack, username: str) -> UUID:
    headers = fixture_headers(qa, username)
    async with httpx.AsyncClient(timeout=15) as client:
        response = await client.post(
            qa.endpoints["ss"] + "/api/v1/servers/", headers=headers, json={"name": username}
        )
    assert response.status_code == 201, response.text
    return UUID(response.json()["serverId"])


async def test_ss_bootstrap_and_membership_acknowledgement_with_ns_v2(
    qa_stack: QaStack, qa_id: str
):
    if qa_stack.env.get("QA_PUSH_PERMISSION_V2_ENABLED") != "true":
        pytest.skip("QA_PUSH_PERMISSION_V2_ENABLED=true selects the SS–NS v2 contract")
    async with asyncio.timeout(100):
        while (
            await asyncio.to_thread(
                read_ss,
                qa_stack,
                "SELECT generation FROM push_permission_delivery_state WHERE singleton",
            )
            != "2"
        ):
            await asyncio.sleep(1)

    username = f"push-{qa_id}"
    headers = fixture_headers(qa_stack, username)
    async with httpx.AsyncClient(timeout=15) as client:
        installed = await client.put(
            qa_stack.endpoints["ns"] + f"/api/v1/notifications/installations/{uuid4()}",
            headers=headers,
            json={"platform": "android", "token": f"ExpoPushToken[{username}]"},
        )
        assert installed.status_code == 204, installed.text
        created = await client.post(
            qa_stack.endpoints["ss"] + "/api/v1/servers/",
            headers=headers,
            json={"name": username},
        )
        assert created.status_code == 201, created.text

    server_id = UUID(created.json()["serverId"])
    async with asyncio.timeout(20):
        while (
            await asyncio.to_thread(
                read_ss,
                qa_stack,
                "SELECT generation FROM push_permission_obligations"
                f" WHERE server_id='{server_id}' AND reason='server_created'"
                " AND completed_at IS NOT NULL",
            )
            != "2"
        ):
            await asyncio.sleep(0.5)
    await wait_for_binding(
        qa_stack,
        f"message.notification.server.{server_id}.canal.*.v1",
        "notifications.message.created.server.v1",
    )

    async with (
        httpx.AsyncClient(base_url=qa_stack.management, auth=("guest", "guest")) as broker,
        asyncio.timeout(10),
    ):
        while True:
            delayed = (
                (await broker.get("/api/queues/%2F/server.push-permissions.retry.15.v2"))
                .raise_for_status()
                .json()
            )
            if delayed["messages"] >= 1:
                break
            await asyncio.sleep(0.5)

    async with RabbitBroker(qa_stack.amqp) as broker:
        server_events = RabbitExchange("server.events", type=ExchangeType.TOPIC, durable=True)
        requests = await broker.declare_exchange(
            RabbitExchange("request-to.server", type=ExchangeType.TOPIC, durable=True)
        )
        witness = await broker.declare_queue(RabbitQueue("", exclusive=True, auto_delete=True))
        await witness.bind(requests, "notifications.permissions.generation-response.v2")

        async def command(action, **fields):
            request = str(uuid4())
            kind = f"server.permissions.generation-{action}"
            await broker.publish(
                {
                    "eventId": request,
                    "source": "server",
                    "version": 2,
                    "type": kind,
                    "operationKey": f"qa-restore:{qa_id}",
                    **fields,
                },
                exchange=server_events,
                routing_key=f"{kind}.v2",
                persist=True,
            )
            async with asyncio.timeout(10):
                while True:
                    reply = await witness.get(fail=False)
                    if reply:
                        body = json.loads(reply.body)
                        await reply.ack()
                        if body["correlationId"] == request:
                            return body["payload"]
                    await asyncio.sleep(0.1)

        allocation = await command("allocate")
        assert allocation["generation"] == 3
        assert (await command("activate", generation=3))["adoptedGeneration"] == 3

    async with httpx.AsyncClient(timeout=15) as client:
        response = await client.post(
            qa_stack.endpoints["ss"] + "/api/v1/servers/",
            headers=headers,
            json={"name": f"restore-{qa_id}"},
        )
        assert response.status_code == 201, response.text
    second = UUID(response.json()["serverId"])
    async with asyncio.timeout(25):
        while (
            await asyncio.to_thread(
                read_ss,
                qa_stack,
                "SELECT generation || ':' || attempts"
                " FROM push_permission_obligations"
                f" WHERE server_id='{second}' AND reason='server_created'"
                " AND completed_at IS NOT NULL",
            )
            != "3:2"
        ):
            await asyncio.sleep(0.5)


async def test_ss_replays_same_obligation_when_applied_result_is_lost_and_ns_restarts(
    qa_v2: QaStack, qa_id: str
):
    epoch = await current_generation(qa_v2)
    async with RabbitBroker(qa_v2.amqp) as broker:
        notices = await watch(broker, EVENTS, CHANGE_KEY)
        async with withhold_ss_result(broker, RESULT_KEY) as withheld:
            server = await create_server(qa_v2, f"lost-ack-{qa_id}")
            notice = await receive_matching(notices, lambda body: body["serverId"] == str(server))
            lost = await receive_matching(
                withheld, lambda body: body["correlationId"] == notice["eventId"]
            )
            assert lost["payload"]["status"] == "applied"
            await wait_until_published(qa_v2, lost)
            event_id = UUID(notice["eventId"])
            sql = (
                "SELECT attempts || ':' || (completed_at IS NOT NULL)::text"
                f" FROM push_permission_obligations WHERE event_id='{event_id}'"
            )
            assert await asyncio.to_thread(read_ss, qa_v2, sql) == "1:false"
            await restart_service(qa_v2, "ns")

        results = await watch(broker, REQUESTS, RESULT_KEY)
        # Move just this obligation to its next window and signal the normal dispatch route.
        await asyncio.to_thread(
            read_ss,
            qa_v2,
            "UPDATE push_permission_obligations SET next_attempt_at=clock_timestamp()"
            f" WHERE event_id='{event_id}' AND completed_at IS NULL",
        )
        await broker.publish(
            {"eventId": str(event_id)}, exchange=REQUESTS, routing_key=WAKE_KEY, persist=True
        )
        resent = await receive_matching(notices, lambda body: body["serverId"] == str(server))
        replayed = await receive_matching(
            results, lambda body: body["correlationId"] == str(event_id)
        )
        assert resent == notice
        assert replayed == lost
        assert replayed["payload"]["generation"] == epoch
        await wait_for_postgres(qa_v2, "qa_servers", sql, lambda value: value == "2:true")


async def test_ss_replays_activation_after_restart_when_ns_already_adopted_generation(
    qa_v2: QaStack, qa_id: str
):
    epoch = await current_generation(qa_v2)
    key = f"qa-activation:{qa_id}"
    allocation_id = uuid4()
    activation_id = uuid4()
    async with RabbitBroker(qa_v2.amqp) as broker:
        generations = await watch(broker, REQUESTS, GENERATION_KEY)
        activations = await watch(broker, EVENTS, ACTIVATE_KEY)
        await broker.publish(
            {
                "eventId": str(allocation_id),
                "type": "server.permissions.generation-allocate",
                "source": "server",
                "version": 2,
                "operationKey": key,
            },
            exchange=EVENTS,
            routing_key="server.permissions.generation-allocate.v2",
            persist=True,
        )
        allocated = await receive_matching(
            generations, lambda body: body["correlationId"] == str(allocation_id)
        )
        new_epoch = allocated["payload"]["generation"]
        assert new_epoch == epoch + 1
        async with withhold_ss_result(broker, GENERATION_KEY) as withheld:
            # Seed the already-allocated stage so the interruption targets the activation reply.
            await asyncio.to_thread(
                read_ss,
                qa_v2,
                "INSERT INTO push_permission_generation_jobs"
                " (operation_key, request_id, phase, generation)"
                f" VALUES ('{key}', '{activation_id}', 'activate', {new_epoch})",
            )
            await broker.publish(
                {"eventId": str(activation_id)},
                exchange=REQUESTS,
                routing_key=WAKE_KEY,
                persist=True,
            )
            first = await receive_matching(
                activations, lambda body: body["eventId"] == str(activation_id)
            )
            lost = await receive_matching(
                withheld, lambda body: body["correlationId"] == str(activation_id)
            )
            assert lost["payload"]["adoptedGeneration"] == new_epoch
            await wait_until_published(qa_v2, lost)
            assert await current_generation(qa_v2) == epoch
            await asyncio.to_thread(
                read_ss,
                qa_v2,
                "UPDATE push_permission_generation_jobs SET next_attempt_at=clock_timestamp()"
                f" WHERE request_id='{activation_id}' AND completed_at IS NULL",
            )

        await restart_service(qa_v2, "ss")
        resent = await receive_matching(
            activations, lambda body: body["eventId"] == str(activation_id)
        )
        assert resent == first
        await wait_for_postgres(
            qa_v2,
            "qa_servers",
            "SELECT attempts || ':' || (completed_at IS NOT NULL)::text"
            f" FROM push_permission_generation_jobs WHERE request_id='{activation_id}'",
            lambda value: value == "2:true",
        )
        assert await current_generation(qa_v2) == new_epoch
        assert (
            await asyncio.to_thread(
                postgres,
                qa_v2,
                "qa_notifications",
                "SELECT assigned || ':' || adopted FROM push_permission_epochs"
                " WHERE environment='qa'",
            )
            == f"{new_epoch}:{new_epoch}"
        )


async def test_recovery_refreshes_a_snapshot_and_removes_an_expired_listener_binding(
    qa_v2: QaStack, qa_id: str
) -> None:
    await current_generation(qa_v2)
    active, expired = f"active-{qa_id}", f"expired-{qa_id}"
    active_installation, expired_installation = uuid4(), uuid4()
    database = "qa_notifications"
    async with httpx.AsyncClient(timeout=15) as client:
        for username, installation in (
            (active, active_installation),
            (expired, expired_installation),
        ):
            response = await client.put(
                qa_v2.endpoints["ns"] + f"/api/v1/notifications/installations/{installation}",
                headers=fixture_headers(qa_v2, username),
                json={"platform": "android", "token": f"ExpoPushToken[qa-{username}]"},
            )
            assert response.is_success, response.text
    await wait_for_binding(qa_v2, dm_push_key(expired))
    snapshot = (
        "SELECT request_id FROM push_permission_lookups"
        f" WHERE environment='qa' AND kind='memberships' AND owner='{active}'"
        " AND snapshot_expires_at > now()"
    )
    original = await wait_for_postgres(qa_v2, database, snapshot, bool)

    # Advance only the isolated fixtures. There is no installation write event on TTL expiry.
    await asyncio.to_thread(
        postgres,
        qa_v2,
        database,
        "ALTER TABLE push_installations DISABLE TRIGGER push_track_installation_binding;"
        f" UPDATE push_installations SET expires_at=now()"
        f" WHERE installation_id='{expired_installation}';"
        " ALTER TABLE push_installations ENABLE TRIGGER push_track_installation_binding;"
        " UPDATE push_permission_lookups SET snapshot_expires_at=now(), deadline=now()"
        f" WHERE environment='qa' AND kind='memberships' AND owner='{active}';"
        " UPDATE push_permission_recovery SET bucket=bucket-1"
        " WHERE environment='qa' AND completed;",
    )
    await restart_service(qa_v2, "ns")

    await wait_for_binding(qa_v2, dm_push_key(expired), present=False)
    await wait_for_binding(qa_v2, dm_push_key(active))
    await wait_for_postgres(
        qa_v2, database, snapshot, lambda value: bool(value) and value != original
    )
