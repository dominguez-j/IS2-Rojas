import asyncio
import json
import os
from datetime import UTC, datetime, timedelta
from pathlib import Path
from shutil import copyfile
from unittest.mock import AsyncMock, Mock, call
from uuid import uuid4

import pytest
from faststream.rabbit import RabbitBroker, RabbitQueue
from httpx import ASGITransport, AsyncClient, MockTransport, Request, Response
from sqlalchemy import text
from sqlalchemy.exc import IntegrityError
from sqlalchemy.ext.asyncio import async_sessionmaker

from app.adapter.inbound.messaging.session_revoked import SessionRevocationConsumer
from app.adapter.inbound.messaging.topology import session_revocation_topology
from app.adapter.inbound.web.push_installations import push_installation_api
from app.adapter.outbound.persistence.binding_projection import SqlAlchemyBindingProjection
from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.push_installations import SqlAlchemyPushInstallationRepository
from app.application.model.chat_push import ChannelMessagePush, DirectMessagePush
from app.application.port.outbound.push_installation_repository import (
    InstallationConflict,
    InstallationNotFound,
    InstallationSessionRevoked,
    InstallationTokenConflict,
    LinkedInstallationScope,
    PushDestinationRotation,
)
from app.application.service.chat_push import SendChatPush
from app.application.service.push_installations import PushInstallations
from app.core.config import Settings


@pytest.fixture
async def installations(postgres_sessions):
    return SqlAlchemyPushInstallationRepository(postgres_sessions)


async def test_linked_delivery_is_deduplicated_by_recipient_and_rechecked_before_send(
    installations, postgres_sessions
):
    now = datetime.now(UTC)
    service = PushInstallations(
        installations, "test", timedelta(days=15), clock=lambda: now, associations=installations
    )
    linked = service.linked
    assert linked is not None
    device, gateway = uuid4(), uuid4()
    a = linked.scope(device, "alice", uuid4(), gateway)
    b = linked.scope(device, "bob", uuid4(), gateway)
    backup = linked.scope(uuid4(), "alice", uuid4(), uuid4())
    async with postgres_sessions.begin() as session:
        await session.execute(text("SELECT push_reset_legacy_and_enable_multicuenta('test')"))
    await linked.put_transport(a, "android", "expo", "ExpoPushToken[shared]", None)
    await linked.put_transport(backup, "android", "expo", "ExpoPushToken[backup]", None)
    await linked.renew_association(a, None)
    await linked.renew_association(b, None)
    await linked.renew_association(backup, None)
    store = SqlAlchemyChatPushStore(postgres_sessions)
    sender = AsyncMock()
    delivery = SendChatPush(store, sender, "test", clock=lambda: now)
    channel = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "sender", "text")
    await asyncio.gather(
        *(delivery.execute_channel(channel, ["alice", "bob", "bob", "sender"]) for _ in range(2))
    )
    assert sorted(
        (c.args[1], c.kwargs["recipient"].username) for c in sender.send.await_args_list
    ) == [
        ("ExpoPushToken[backup]", "alice"),
        ("ExpoPushToken[shared]", "alice"),
        ("ExpoPushToken[shared]", "bob"),
    ]
    pending = next(
        item
        for item in await store.dm_tokens("test", "alice", "sender", now)
        if item.installation_id == device
    )
    assert await service.revoke_session(a.session_id, now) == 1
    assert await service.revoke_session(a.session_id, now) is None
    dm = DirectMessagePush(uuid4(), uuid4(), "sender", "alice", "text")
    assert not await store.claim_delivery("test", pending, dm, now)
    sender.reset_mock()
    await delivery.execute(dm)
    sender.send.assert_awaited_once()
    assert sender.send.await_args.args[1] == "ExpoPushToken[backup]"
    assert (await store.dm_tokens("test", "bob", "sender", now))[0].installation_id == device


async def test_linked_http_registers_two_accounts_on_one_destination(
    postgres_sessions, installations
):
    now = datetime.now(UTC)
    clock = Mock(return_value=now)
    service = PushInstallations(
        installations, "test", timedelta(days=15), clock=clock, associations=installations
    )
    api = push_installation_api(lambda: service)
    association_contract = api.openapi()["paths"][
        "/api/v1/notifications/destinations/{destination_id}/association"
    ]
    assert "ETag" in association_contract["patch"]["responses"]["204"]["headers"]
    assert association_contract["put"]["security"] == [{"HTTPBearer": []}]
    transport_path = f"/api/v1/notifications/destinations/{uuid4()}"
    association_path = f"{transport_path}/association"
    device, a_session, b_session = uuid4(), uuid4(), uuid4()

    def principal(username, sid, gateway_id=device):
        return {
            "X-Discordia-Username": username,
            "X-Discordia-Session-Id": str(sid),
            "X-Discordia-Installation-Id": str(gateway_id),
        }

    a = principal("alice", a_session)
    b = principal("bob", b_session)
    foreign = principal("alice", uuid4(), uuid4())
    token = "ExpoPushToken[linked]"
    payload = {"platform": "android", "token": token}
    legacy_id, other_id = uuid4(), uuid4()
    await service.register(legacy_id, "alice", a_session, "android", token, None)
    other = PushInstallations(installations, "other", timedelta(days=15), clock=clock)
    await other.register(other_id, "alice", a_session, "android", token, None)
    legacy_path = f"/api/v1/notifications/installations/{legacy_id}"
    activate = text("SELECT push_reset_legacy_and_enable_multicuenta('test')")
    async with AsyncClient(transport=ASGITransport(app=api), base_url="http://ns") as client:
        assert (await client.put(transport_path, headers=a, json=payload)).status_code == 503
        async with postgres_sessions.begin() as session:
            await session.execute(text("SELECT push_backfill_legacy_installations('test')"))
            assert await session.scalar(activate) == 1
            assert not await session.scalar(
                text("""
                SELECT EXISTS (SELECT FROM push_destinations WHERE environment = 'test')
                """)
            )
        assert (await other.get_lease(other_id, "alice", a_session)).active
        assert (await client.put(legacy_path, headers=a, json=payload)).status_code == 410
        assert (await client.get(legacy_path, headers=a)).status_code == 404
        registered = await asyncio.gather(
            *(client.put(transport_path, headers=account, json=payload) for account in (a, b))
        )
        assert [r.status_code for r in registered] == [204, 204]
        generation = registered[0].headers["etag"]
        assert registered[1].headers["etag"] == generation
        assert (await client.put(transport_path, headers=foreign, json=payload)).status_code == 409
        assert (await client.get(transport_path, headers=foreign)).status_code == 404
        assert (await client.get(association_path, headers=a)).status_code == 404
        assert (await client.get(transport_path, headers=a)).headers["etag"] == generation

        lease_a, lease_b = await asyncio.gather(
            *(client.put(association_path, headers=account) for account in (a, b))
        )
        assert [lease_a.status_code, lease_b.status_code] == [200, 200]
        assert lease_a.headers["etag"] != lease_b.headers["etag"]
        assert lease_a.headers["cache-control"] == "no-store"
        assert datetime.fromisoformat(lease_a.json()["expiresAt"]) == now + timedelta(days=15)
        assert (await client.get(association_path, headers=foreign)).status_code == 404
        assert (
            await client.patch(association_path, headers=a, json={"paused": True})
        ).status_code == 428
        paused = await client.patch(
            association_path,
            headers={**a, "If-Match": lease_a.headers["etag"]},
            json={"paused": True},
        )
        assert paused.status_code == 204
        stale = await client.patch(
            association_path,
            headers={**a, "If-Match": lease_a.headers["etag"]},
            json={"paused": False},
        )
        assert stale.status_code == 412
        rotated = await client.put(
            transport_path,
            headers={**a, "If-Match": generation},
            json={**payload, "token": "ExpoPushToken[new]"},
        )
        assert rotated.status_code == 204
        assert rotated.headers["etag"] != generation
        stale_rotation = await client.put(
            transport_path, headers={**a, "If-Match": generation}, json=payload
        )
        assert stale_rotation.status_code == 412
        unchanged = await client.get(association_path, headers=b)
        assert unchanged.headers["etag"] == lease_b.headers["etag"]
        assert unchanged.json() == lease_b.json()
        repeated = await client.put(association_path, headers=b)
        assert repeated.headers["etag"] == lease_b.headers["etag"]
        assert repeated.json() == lease_b.json()
        async with postgres_sessions.begin() as session:
            assert await session.scalar(activate) == 0
        assert (await client.get(association_path, headers=b)).json() == lease_b.json()

        clock.return_value = now + timedelta(days=16)
        reauthenticated = principal("alice", uuid4())
        recovered = await client.put(
            association_path, headers={**reauthenticated, "If-Match": paused.headers["etag"]}
        )
        assert recovered.status_code == 200
        assert recovered.json()["paused"] is True
        assert recovered.json()["expiresAt"] == lease_a.json()["expiresAt"]
        assert await service.revoke_session(a_session, clock.return_value) == 0
        removed = await client.delete(
            association_path, headers={**reauthenticated, "If-Match": recovered.headers["etag"]}
        )
        assert removed.status_code == 204
        assert (await client.get(association_path, headers=reauthenticated)).status_code == 404
        assert (await client.put(association_path, headers=reauthenticated)).status_code == 412
        renewed = await client.put(
            association_path, headers={**b, "If-Match": lease_b.headers["etag"]}
        )
        assert renewed.status_code == 200
        assert datetime.fromisoformat(renewed.json()["expiresAt"]) == now + timedelta(days=31)


async def test_linked_transport_cannot_claim_a_legacy_endpoint(postgres_sessions, installations):
    service = PushInstallations(
        installations, "test", timedelta(days=15), associations=installations
    )
    token = "ExpoPushToken[legacy-owner]"
    sid = uuid4()
    await service.register(uuid4(), "alice", sid, "android", token, None)
    async with postgres_sessions.begin() as session:
        await session.execute(text("INSERT INTO push_multicuenta_environments VALUES ('test')"))
    path = f"/api/v1/notifications/destinations/{uuid4()}"
    api = push_installation_api(lambda: service)
    async with AsyncClient(transport=ASGITransport(app=api), base_url="http://ns") as client:
        payload = {"platform": "android", "token": token}
        headers = {"X-Discordia-Username": "alice", "X-Discordia-Session-Id": str(sid)}
        assert (await client.put(path, headers=headers, json=payload)).status_code == 401
        result = await client.put(
            path,
            headers={**headers, "X-Discordia-Installation-Id": str(uuid4())},
            json=payload,
        )
        assert result.status_code == 409
        assert token not in result.text


async def test_linked_web_push_registers_wns_destination_and_makes_it_eligible(
    postgres_sessions, installations
) -> None:
    now = datetime.now(UTC)
    service = PushInstallations(
        installations, "test", timedelta(days=15), clock=lambda: now, associations=installations
    )
    async with postgres_sessions.begin() as session:
        await session.execute(text("SELECT push_reset_legacy_and_enable_multicuenta('test')"))

    destination = uuid4()
    path = f"/api/v1/notifications/destinations/{destination}"
    headers = {
        "X-Discordia-Username": "alice",
        "X-Discordia-Session-Id": str(uuid4()),
        "X-Discordia-Installation-Id": str(uuid4()),
    }
    endpoint = "https://wns2-test1.notify.windows.com/w/?token=synthetic%2Fsubscription"
    subscription = {"endpoint": endpoint, "keys": {"p256dh": "browser-key", "auth": "synthetic"}}
    payload = {"platform": "web", "provider": "webpush", "token": json.dumps(subscription)}
    store = SqlAlchemyChatPushStore(postgres_sessions)
    api = push_installation_api(lambda: service)
    async with AsyncClient(transport=ASGITransport(app=api), base_url="http://ns") as client:
        assert (await client.get(path, headers=headers)).status_code == 404
        registered = await client.put(path, headers=headers, json=payload)
        assert registered.status_code == 204
        transport_etag = registered.headers["etag"]
        assert (await client.get(path, headers=headers)).headers["etag"] == transport_etag
        assert await store.dm_tokens("test", "alice", "sender", now) == []

        associated = await client.put(f"{path}/association", headers=headers)
        assert associated.status_code == 200
        assert associated.json()["active"] is True
        lease = await client.get(f"{path}/association", headers=headers)
        assert lease.headers["etag"] == associated.headers["etag"]

        conflict = await client.put(
            f"/api/v1/notifications/destinations/{uuid4()}",
            headers={**headers, "X-Discordia-Installation-Id": str(uuid4())},
            json=payload,
        )
        assert conflict.status_code == 409
        assert endpoint not in conflict.text

    (eligible,) = await store.dm_tokens("test", "alice", "sender", now)
    assert eligible.installation_id == destination
    assert eligible.provider == "webpush"
    assert f'"{eligible.version}"' == transport_etag
    assert json.loads(eligible.token) == subscription


async def test_multicuenta_projection_and_generations_are_independent(
    postgres_engine, postgres_sessions, installations
) -> None:
    now = datetime.now(UTC)
    expires = now + timedelta(days=4)
    shared, backup, generation = uuid4(), uuid4(), uuid4()
    gateway_installation = uuid4()
    a = LinkedInstallationScope("test", shared, "alice", uuid4(), gateway_installation)
    b = LinkedInstallationScope("test", shared, "bob", uuid4(), gateway_installation)
    versions = [uuid4() for _ in range(3)]
    async with postgres_sessions.begin() as session:
        await session.execute(text("INSERT INTO push_multicuenta_environments VALUES ('test')"))
        await session.execute(
            text("""
            INSERT INTO push_destinations (
                environment, destination_id, platform, provider, push_token, provider_identity,
                generation, updated_at, gateway_installation_id
            ) VALUES ('test', :id, 'android', 'expo', :token, :token, :generation, :now, :gateway)
            """),
            [
                {
                    "id": shared,
                    "token": "ExpoPushToken[shared]",
                    "generation": generation,
                    "now": now,
                    "gateway": gateway_installation,
                },
                {
                    "id": backup,
                    "token": "ExpoPushToken[backup]",
                    "generation": uuid4(),
                    "now": now,
                    "gateway": uuid4(),
                },
            ],
        )
        await session.execute(
            text("""
            INSERT INTO push_installation_accounts (
                environment, destination_id, username, session_id, registration_version,
                expires_at, updated_at
            ) VALUES ('test', :id, :name, :sid, :version, :expires, :now)
            """),
            [
                {
                    "id": device,
                    "name": scope.username,
                    "sid": scope.session_id,
                    "version": version,
                    "expires": expires,
                    "now": now,
                }
                for device, scope, version in zip(
                    (shared, shared, backup), (a, b, a), versions, strict=True
                )
            ],
        )
    store = SqlAlchemyChatPushStore(postgres_sessions)
    projection = SqlAlchemyBindingProjection(
        postgres_engine, postgres_sessions, "test", dm_enabled=True
    )
    await projection.bootstrap()
    while await projection.reconcile_account() is not None:
        pass
    [old] = await store.dm_tokens("test", "bob", "sender", now)
    assert old.version == generation
    notification = ChannelMessagePush(uuid4(), uuid4(), uuid4(), "sender", "message")
    channel_destinations = await store.channel_tokens("test", ["alice", "bob"], notification, now)
    assert [d.installation_id for d in channel_destinations].count(shared) == 2
    assert len(channel_destinations) == 3

    a_version, b_version, new_generation = await asyncio.gather(
        installations.set_association_paused(a, versions[0], True, now),
        installations.set_association_paused(b, versions[1], True, now),
        installations.rotate_destination(
            PushDestinationRotation(
                "test", shared, gateway_installation, generation, "ExpoPushToken[rotated]", now
            )
        ),
    )
    assert a_version != versions[0] and b_version != versions[1] and new_generation != generation
    with pytest.raises(InstallationConflict):
        await installations.set_association_paused(a, versions[0], False, now)
    with pytest.raises(InstallationConflict):
        await installations.rotate_destination(
            PushDestinationRotation(
                "test", shared, gateway_installation, generation, "ExpoPushToken[old]", now
            )
        )
    with pytest.raises(InstallationNotFound):
        await installations.rotate_destination(
            PushDestinationRotation(
                "test", shared, uuid4(), new_generation, "ExpoPushToken[elsewhere]", now
            )
        )
    assert await store.active_users("test", now) == ["alice"]
    b_version = await installations.set_association_paused(b, b_version, False, now)
    await store.invalidate_destination("test", old, now)
    [current] = await store.dm_tokens("test", "bob", "sender", now)
    assert current.version == new_generation
    while await projection.reconcile_account() is not None:
        pass

    await store.invalidate_destination("test", current, now)
    async with postgres_sessions() as session:
        assert set(
            await session.scalars(
                text("""
            SELECT username FROM push_binding_dirty_accounts WHERE environment = 'test'
            """)
            )
        ) == {"alice", "bob"}
        rows = (
            await session.execute(
                text("""
            SELECT username, registration_version, expires_at, paused
            FROM push_installation_accounts WHERE destination_id = :id
            """),
                {"id": shared},
            )
        ).all()
        assert set(rows) == {
            ("alice", a_version, expires, True),
            ("bob", b_version, expires, False),
        }
    assert await store.active_users("test", now) == ["alice"]
    assert await store.active_users("test", expires) == []
    assert await installations.revoke_session("test", b.session_id, now) == 1
    assert await installations.revoke_session("test", b.session_id, now) is None
    assert await store.active_users("test", now) == ["alice"]


async def test_multicuenta_web_rotation_reserves_provider_endpoint(
    installations, postgres_sessions
):
    now = datetime.now(UTC)
    first, second, gateway, generation = uuid4(), uuid4(), uuid4(), uuid4()
    endpoints = ("https://push.example/first", "https://push.example/second")
    async with postgres_sessions.begin() as session:
        await session.execute(
            text("""
                INSERT INTO push_destinations (
                    environment, destination_id, gateway_installation_id, platform, provider,
                    push_token, provider_identity, generation, updated_at
                ) VALUES ('test', :id, :gateway, 'web', 'webpush', :token, :endpoint, :gen, :now)
                """),
            [
                {
                    "id": device,
                    "gateway": owner,
                    "endpoint": endpoint,
                    "token": json.dumps({"endpoint": endpoint}),
                    "now": now,
                    "gen": version,
                }
                for device, owner, endpoint, version in zip(
                    (first, second),
                    (gateway, uuid4()),
                    endpoints,
                    (generation, uuid4()),
                    strict=True,
                )
            ],
        )
    conflicting = json.dumps({"keys": {"p256dh": "new"}, "endpoint": endpoints[1]})
    with pytest.raises(InstallationTokenConflict):
        await installations.rotate_destination(
            PushDestinationRotation("test", first, gateway, generation, conflicting, now)
        )
    rotated = json.dumps({"keys": {"p256dh": "new"}, "endpoint": endpoints[0]})
    change = PushDestinationRotation("test", first, gateway, generation, rotated, now)
    new_generation = await installations.rotate_destination(change)
    assert new_generation != generation
    retry = PushDestinationRotation("test", first, gateway, new_generation, rotated, now)
    assert await installations.rotate_destination(retry) == new_generation


async def test_expo_cutover_removes_fcm_and_preserves_expo_on_restart(postgres_engine, tmp_path):
    migrations = Path("migrations")
    cutover = migrations / "011_retire_direct_fcm_push.sql"
    for migration in migrations.glob("*.sql"):
        if migration.name < cutover.name:
            copyfile(migration, tmp_path / migration.name)
    await run_migrations(postgres_engine, tmp_path)

    insert = text("""
        INSERT INTO push_installations (
            environment, installation_id, username, session_id, platform, push_token,
            registration_version, expires_at, updated_at, provider
        ) VALUES (
            'test', :id, :username, :session, 'android', :token, :version,
            now() + interval '1 day', now(), :provider
        )
    """)
    select_installations = text("""
        SELECT environment, installation_id, username, session_id, platform, push_token,
               registration_version, expires_at, updated_at, provider
        FROM push_installations
    """)
    legacy = dict(
        id=uuid4(),
        session=uuid4(),
        version=uuid4(),
        token="native:old",
        provider="fcm",
        username="legacy",
    )
    expo = dict(
        id=uuid4(),
        session=uuid4(),
        version=uuid4(),
        token="ExpoPushToken[keep]",
        provider="expo",
        username="reader",
    )
    async with postgres_engine.begin() as connection:
        await connection.execute(insert, [legacy, expo])
        await connection.execute(
            text("INSERT INTO push_dm_bindings VALUES ('test', 'legacy'), ('test', 'reader')")
        )
        before = (await connection.execute(select_installations)).all()
    preserved = [row for row in before if row.provider == "expo"]

    for _ in range(2):
        await run_migrations(postgres_engine, migrations)
        # A new process starts with an empty prepared-statement cache after the DDL.
        await postgres_engine.dispose()
        async with postgres_engine.connect() as connection:
            assert (await connection.execute(select_installations)).all() == preserved
            assert await connection.scalar(text("SELECT paused FROM push_installations")) is False
        with pytest.raises(IntegrityError, match="ck_push_installation_provider"):
            async with postgres_engine.begin() as connection:
                await connection.execute(insert, legacy)

    store = SqlAlchemyChatPushStore(async_sessionmaker(postgres_engine))
    async with store.dm_binding_plan("test", datetime.now(UTC)) as plan:
        assert plan == ({"reader"}, {"legacy"})


async def test_versions_protect_rebind_rotation_and_logout(installations) -> None:
    service = PushInstallations(installations, "test", timedelta(days=30))
    device, first, second = uuid4(), uuid4(), uuid4()
    token = "ExpoPushToken[one]"
    first_version, duplicate = await asyncio.gather(
        *(service.register(device, "first", first, "android", token, None) for _ in range(2))
    )
    assert duplicate == first_version

    with pytest.raises(InstallationConflict):
        await service.register(device, "second", second, "android", token, None)
    second_version = await service.register(
        device, "second", second, "android", token, first_version
    )
    assert second_version != first_version
    with pytest.raises(InstallationNotFound):
        await service.unregister(device, "first", first, first_version)
    with pytest.raises(InstallationConflict):
        await service.register(device, "first", first, "android", token, first_version)

    rotated = await service.register(
        device, "second", second, "android", "ExpoPushToken[two]", second_version
    )
    with pytest.raises(InstallationConflict):
        await service.unregister(device, "second", second, second_version)
    deleted = await service.unregister(device, "second", second, rotated)
    assert deleted != rotated
    assert await service.unregister(device, "second", second, rotated) == deleted
    with pytest.raises(InstallationConflict):
        await service.register(device, "second", second, "android", "ExpoPushToken[two]", rotated)
    with pytest.raises(InstallationConflict):
        await service.register(device, "second", second, "android", "ExpoPushToken[two]", None)


async def test_token_uniqueness_is_scoped_to_environment_and_expired_tokens_are_reusable(
    installations,
) -> None:
    now = datetime(2026, 1, 1, tzinfo=UTC)
    service = PushInstallations(installations, "test", timedelta(days=1), clock=lambda: now)
    other_env = PushInstallations(installations, "other", timedelta(days=1), clock=lambda: now)
    device, other_device, session = uuid4(), uuid4(), uuid4()
    token = "ExpoPushToken[shared]"
    version = await service.register(device, "first", session, "ios", token, None)
    await other_env.register(device, "second", session, "ios", token, None)
    with pytest.raises(InstallationConflict):
        await service.register(other_device, "first", session, "ios", token, None)
    now += timedelta(days=2)
    transferred = await service.register(other_device, "first", session, "ios", token, None)
    await service.unregister(other_device, "first", session, transferred)
    with pytest.raises(InstallationConflict):
        await service.register(device, "first", session, "ios", token, version)


async def test_http_round_trip_with_postgres(installations) -> None:
    service = PushInstallations(installations, "test", timedelta(days=30))
    device = uuid4()
    session_id = uuid4()
    app = push_installation_api(lambda: service)
    path = f"/api/v1/notifications/installations/{device}"
    data = {"platform": "android", "token": "ExpoPushToken[http-round-trip]"}
    headers = {"X-Discordia-Username": "first", "X-Discordia-Session-Id": str(session_id)}

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        registered = await client.put(path, json=data, headers=headers)
        assert registered.status_code == 204
        version = registered.headers["etag"]
        duplicate = await client.put(path, json=data, headers=headers)
        assert duplicate.status_code == 204
        assert duplicate.headers["etag"] == version

        deleted = await client.delete(path, headers={**headers, "If-Match": version})
        assert deleted.status_code == 204
        assert deleted.headers["etag"] != version
        stale = await client.put(path, json=data, headers={**headers, "If-Match": version})
        assert stale.status_code == 412

        enabled_again = await client.put(
            path, json=data, headers={**headers, "If-Match": deleted.headers["etag"]}
        )
        assert enabled_again.status_code == 204
        assert enabled_again.headers["etag"] != deleted.headers["etag"]


async def test_revocation_is_idempotent_isolated_and_fences_late_registration(
    installations,
) -> None:
    service = PushInstallations(installations, "test", timedelta(days=30))
    other_env = PushInstallations(installations, "other", timedelta(days=30))
    device, second_device, sid, another_sid = uuid4(), uuid4(), uuid4(), uuid4()
    token = "ExpoPushToken[revoked-device]"
    second_token = "ExpoPushToken[second-revoked-device]"
    version = await service.register(device, "first", sid, "ios", token, None)
    await service.register(second_device, "first", sid, "android", second_token, None)
    other_version = await other_env.register(device, "first", sid, "ios", token, None)
    now = datetime.now(UTC)

    results = await asyncio.gather(*(service.revoke_session(sid, now) for _ in range(2)))
    assert set(results) == {2, None}

    with pytest.raises(InstallationSessionRevoked):
        await service.register(device, "first", sid, "ios", token, version)
    with pytest.raises(InstallationSessionRevoked):
        await service.register(uuid4(), "first", sid, "android", second_token, None)
    assert await other_env.register(device, "first", sid, "ios", token, None) == other_version
    rebound = await service.register(device, "first", another_sid, "ios", token, version)
    await service.revoke_session(sid, now)
    assert await service.register(device, "first", another_sid, "ios", token, None) == rebound
    await service.register(uuid4(), "first", another_sid, "android", second_token, None)


@pytest.mark.parametrize("multicuenta", [False, True])
async def test_lavinmq_fanout_reaches_ns_and_another_queue(
    installations, postgres_sessions, multicuenta
) -> None:
    url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required for the LavinMQ integration test")

    scope = uuid4().hex
    settings = Settings(
        session_revoked_exchange=f"test.session.revoked.{scope}",
        session_revoked_queue=f"test.notifications.{scope}",
    )
    topology = session_revocation_topology(settings)
    service = PushInstallations(
        installations, "test", timedelta(days=30), associations=installations
    )
    device, sid, event_id = uuid4(), uuid4(), uuid4()
    token = "ExpoPushToken[fanout]"
    linked = service.linked
    assert linked is not None
    gateway = uuid4()
    own = linked.scope(device, "first", sid, gateway)
    other = linked.scope(device, "second", uuid4(), gateway)
    if multicuenta:
        async with postgres_sessions.begin() as session:
            await session.execute(text("SELECT push_reset_legacy_and_enable_multicuenta('test')"))
        await linked.put_transport(own, "ios", "expo", token, None)
        await linked.renew_association(own, None)
        surviving = await linked.renew_association(other, None)
    else:
        await service.register(device, "first", sid, "ios", token, None)
    payload = {
        "event_id": str(event_id),
        "session_id": str(sid),
        "occurred_at": datetime.now(UTC).isoformat(),
    }

    async with RabbitBroker(url) as broker:
        consumer = SessionRevocationConsumer(broker, topology, lambda: service)
        consumer.register()
        exchange = await broker.declare_exchange(topology.exchange)
        queue = await broker.declare_queue(topology.queue)
        await queue.bind(exchange)
        witness = await broker.declare_queue(RabbitQueue(f"test.witness.{scope}", durable=True))
        await witness.bind(exchange)
        try:
            await broker.publish(payload, exchange=topology.exchange, persist=True)
            copy = await witness.get(timeout=5)
            assert copy is not None
            assert json.loads(copy.body) == payload
            await copy.ack()
            await broker.start()

            async with asyncio.timeout(5):
                while True:
                    try:
                        if multicuenta:
                            await linked.get_association(own)
                        else:
                            await service.register(device, "first", sid, "ios", token, None)
                    except InstallationSessionRevoked:
                        break
                    await asyncio.sleep(0.05)
            if multicuenta:
                assert await linked.get_association(other) == surviving
        finally:
            await witness.delete(if_unused=False, if_empty=False)


async def test_chat_push_filters_on_mute_revocation_expiration_and_environment(postgres_sessions):
    from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
    from app.application.model.chat_push import PushMute

    now = datetime(2026, 11, 12, tzinfo=UTC)
    service = PushInstallations(
        SqlAlchemyPushInstallationRepository(postgres_sessions),
        "test",
        timedelta(minutes=1),
        clock=lambda: now,
    )
    store = SqlAlchemyChatPushStore(postgres_sessions)
    first, second = uuid4(), uuid4()
    await service.register(uuid4(), "ana.lopez", first, "ios", "token-a", None)
    await service.register(uuid4(), "ana.lopez", second, "android", "token-b", None)

    async with store.dm_binding_plan("test", now) as plan:
        assert plan == ({"ana.lopez"}, set())
    assert {item.token for item in await store.dm_tokens("test", "ana.lopez", "bruno", now)} == {
        "token-a",
        "token-b",
    }
    assert await store.dm_tokens("other", "ana.lopez", "bruno", now) == []

    mute_until = now + timedelta(seconds=30)
    await store.put_user_mute("test", "ana.lopez", "bruno", PushMute(mute_until))
    assert await store.dm_tokens("test", "ana.lopez", "bruno", now) == []
    assert len(await store.dm_tokens("test", "ana.lopez", "otro", now)) == 2
    assert len(await store.dm_tokens("test", "ana.lopez", "bruno", mute_until)) == 2
    await store.put_user_mute("test", "ana.lopez", "bruno", PushMute(None))
    assert await store.dm_tokens("test", "ana.lopez", "bruno", mute_until) == []
    await store.delete_user_mute("test", "ana.lopez", "bruno")

    assert await service.revoke_session(first, now) == 1
    assert [item.token for item in await store.dm_tokens("test", "ana.lopez", "bruno", now)] == [
        "token-b"
    ]
    async with store.dm_binding_plan("test", now) as plan:
        assert plan == ({"ana.lopez"}, set())
    now += timedelta(minutes=1)
    assert await store.dm_tokens("test", "ana.lopez", "bruno", now) == []
    async with store.dm_binding_plan("test", now) as plan:
        assert plan == (set(), {"ana.lopez"})
    async with store.dm_binding_plan("test", now) as plan:
        assert plan == (set(), set())


async def test_chat_dm_reaches_expo_once_per_installation_and_respects_mute(
    postgres_sessions, monkeypatch
):
    from app import main
    from app.adapter.inbound.messaging.chat_push import ChatPushConsumer, dm_push_key
    from app.adapter.inbound.messaging.chat_push_bindings import (
        CHAT_PUSH_EXCHANGE,
        DM_PUSH_QUEUE,
        ChatPushBindings,
    )
    from app.adapter.outbound.integration import expo_push_sender
    from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore
    from app.application.model.chat_push import PushMute
    from app.application.service.chat_push import SendChatPush

    url = os.environ.get("NS_TEST_LAVINMQ_URL")
    if not url:
        pytest.skip("NS_TEST_LAVINMQ_URL is required for the LavinMQ integration test")
    store = SqlAlchemyChatPushStore(postgres_sessions)
    installations = PushInstallations(
        SqlAlchemyPushInstallationRepository(postgres_sessions), "test", timedelta(days=1)
    )
    recipient = "ana.lopez"
    device_a, device_b, sid = uuid4(), uuid4(), uuid4()
    token_a, token_b = "ExpoPushToken[chat-a]", "ExpoPushToken[chat-b]"
    await installations.register(device_a, recipient, sid, "android", token_a, None)
    await installations.register(device_b, recipient, sid, "ios", token_b, None)
    requests: list[Request] = []

    def handle_request(request: Request) -> Response:
        requests.append(request)
        return Response(200, json={"data": {"status": "ok", "id": f"ticket-{len(requests)}"}})

    logger = Mock()
    monkeypatch.setattr(expo_push_sender, "log", logger)
    processed = asyncio.Queue()
    message_id = uuid4()
    payload = {
        "eventId": str(uuid4()),
        "messageId": str(message_id),
        "occurredAt": datetime.now(UTC).isoformat(),
        "authorUsername": "bruno",
        "recipientUsername": recipient,
        "scope": "dm",
        "conversationId": str(uuid4()),
        "contentSlice": "hola",
    }
    async with (
        AsyncClient(transport=MockTransport(handle_request)) as client,
        RabbitBroker(url) as primary,
        RabbitBroker(url) as secondary,
    ):
        with monkeypatch.context() as wiring:
            wiring.setattr(
                main, "settings", Settings(push_expo_enabled=True, expo_access_token="test-auth")
            )
            wiring.setattr(main, "expo_client", None)
            wiring.setattr(main.httpx, "AsyncClient", lambda **_: client)
            sender = main.create_push_sender()
        service = SendChatPush(store, sender, "test")
        execute = service.execute

        async def record_execution(notification):
            await execute(notification)
            processed.put_nowait(notification.message_id)

        monkeypatch.setattr(service, "execute", record_execution)
        ChatPushConsumer(lambda: service).register(primary, DM_PUSH_QUEUE)
        ChatPushConsumer(lambda: service).register(secondary, DM_PUSH_QUEUE)
        await primary.start()
        await secondary.start()
        await primary.declare_exchange(CHAT_PUSH_EXCHANGE)
        bindings = ChatPushBindings(primary, store, "test")
        try:
            await bindings.reconcile()
            await primary.publish(
                payload, exchange=CHAT_PUSH_EXCHANGE, routing_key=dm_push_key(recipient)
            )
            assert await asyncio.wait_for(processed.get(), timeout=5) == message_id
            assert len(requests) == 2
            bodies = [json.loads(request.content) for request in requests]
            assert {body["to"] for body in bodies} == {token_a, token_b}
            for request, body in zip(requests, bodies, strict=True):
                assert request.method == "POST"
                assert request.url.path == "/--/api/v2/push/send"
                assert request.headers["Authorization"] == "Bearer test-auth"
                assert body["body"] == payload["contentSlice"]
                assert body["data"] == {
                    "version": 1,
                    "scope": "dm",
                    "messageId": str(message_id),
                    "notificationGroup": f"dm:{payload['conversationId']}",
                    "conversationId": payload["conversationId"],
                }
            assert logger.info.call_args_list == [
                call(
                    "push.expo.accepted",
                    message_id=str(message_id),
                    ticket_id=f"ticket-{number}",
                    outcome="accepted",
                )
                for number in (1, 2)
            ]

            await store.put_user_mute("test", recipient, "bruno", PushMute(None))
            muted_id = uuid4()
            await primary.publish(
                payload | {"eventId": str(uuid4()), "messageId": str(muted_id)},
                exchange=CHAT_PUSH_EXCHANGE,
                routing_key=dm_push_key(recipient),
            )
            assert await asyncio.wait_for(processed.get(), timeout=5) == muted_id
            assert len(requests) == 2
        finally:
            await installations.revoke_session(sid, datetime.now(UTC))
            await bindings.reconcile()


async def test_invalidations_do_not_clear_a_rotated_expo_registration(postgres_sessions):
    from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore

    now = datetime(2026, 11, 12, tzinfo=UTC)
    repository = SqlAlchemyPushInstallationRepository(postgres_sessions)
    service = PushInstallations(repository, "test", timedelta(days=1), clock=lambda: now)
    store = SqlAlchemyChatPushStore(postgres_sessions)
    device, session = uuid4(), uuid4()
    expo = await service.register(device, "reader", session, "android", "ExpoPushToken[old]", None)
    await run_migrations(postgres_sessions.kw["bind"], Path("migrations"))
    (old_destination,) = await store.dm_tokens("test", "reader", "author", now)
    assert old_destination.provider == "expo"
    assert old_destination.version == expo

    rotated = await service.register(
        device, "reader", session, "android", "ExpoPushToken[new]", expo
    )
    await store.invalidate_destination("test", old_destination, now)
    (current,) = await store.dm_tokens("test", "reader", "author", now)
    assert current.version == rotated
    assert current.token == "ExpoPushToken[new]"

    await store.invalidate_destination("test", current, now)
    assert await store.dm_tokens("test", "reader", "author", now) == []
    with pytest.raises(InstallationConflict):
        await service.register(
            device, "reader", session, "android", "ExpoPushToken[stale]", rotated
        )


async def test_binding_reconciliation_claim_is_shared_and_retries_failed_work(postgres_sessions):
    from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore

    primary = SqlAlchemyChatPushStore(postgres_sessions)
    secondary = SqlAlchemyChatPushStore(postgres_sessions)

    with pytest.raises(RuntimeError, match="broker unavailable"):
        async with primary.claim_binding_reconciliation("test", 10) as claimed:
            assert claimed is True
            async with secondary.claim_binding_reconciliation("test", 10) as busy:
                assert busy is None
            raise RuntimeError("broker unavailable")

    async with secondary.claim_binding_reconciliation("test", 10) as claimed:
        assert claimed is True
    async with primary.claim_binding_reconciliation("test", 10) as claimed:
        assert claimed is False
    async with primary.claim_binding_reconciliation("test", None) as claimed:
        assert claimed is True
    async with primary.claim_binding_reconciliation("test", 11) as claimed:
        assert claimed is True


async def test_lease_renewal_and_pause_survive_session_changes(installations, postgres_sessions):
    from app.adapter.outbound.persistence.chat_push import SqlAlchemyChatPushStore

    now = datetime(2026, 11, 25, tzinfo=UTC)
    service = PushInstallations(installations, "test", timedelta(days=15), clock=lambda: now)
    chat = SqlAlchemyChatPushStore(postgres_sessions)
    installation, old_sid, sid = uuid4(), uuid4(), uuid4()
    token = "ExpoPushToken[lease]"
    version = await service.register(installation, "reader", old_sid, "android", token, None)
    lease = await service.get_lease(installation, "reader", old_sid)
    assert lease.expires_at == now + timedelta(days=15)
    now += timedelta(days=3)
    assert (
        await service.register(installation, "reader", old_sid, "android", token, version)
        == version
    )
    assert await service.get_lease(installation, "reader", old_sid) == lease

    rebound = await service.register(installation, "reader", sid, "android", token, version)
    assert rebound != version
    assert await service.revoke_session(old_sid, now) == 0
    assert (await service.get_lease(installation, "reader", sid)).expires_at == lease.expires_at
    with pytest.raises(InstallationNotFound):
        await service.get_lease(installation, "other", sid)
    paused = await service.set_paused(installation, "reader", sid, rebound, True)
    assert await service.set_paused(installation, "reader", sid, rebound, True) == paused
    assert await chat.active_users("test", now) == []
    with pytest.raises(InstallationConflict):
        await service.set_paused(installation, "reader", sid, rebound, False)

    now = lease.expires_at - timedelta(days=1)
    with pytest.raises(InstallationConflict):
        await service.register(installation, "reader", sid, "android", token, rebound)
    assert await service.register(installation, "reader", sid, "android", token, paused) == paused
    renewed = await service.get_lease(installation, "reader", sid)
    assert renewed.paused and renewed.expires_at == now + timedelta(days=15)
    now = renewed.expires_at
    assert not (await service.get_lease(installation, "reader", sid)).active
    registered = await service.register(installation, "reader", sid, "android", token, paused)
    assert registered != paused
    assert (await service.get_lease(installation, "reader", sid)).paused
    assert await chat.active_users("test", now) == []
    await service.set_paused(installation, "reader", sid, registered, False)
    assert await chat.active_users("test", now) == ["reader"]
