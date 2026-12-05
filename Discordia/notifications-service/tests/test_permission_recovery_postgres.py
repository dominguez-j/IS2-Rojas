from asyncio import gather

from sqlalchemy import text

from app.adapter.outbound.persistence.binding_projection import SqlAlchemyBindingProjection
from app.adapter.outbound.persistence.permission_recovery import PostgresPermissionRecovery


async def test_recovery_resumes_an_expired_lease_and_drains_all_batches(postgres_sessions):
    first = PostgresPermissionRecovery(postgres_sessions, "qa")
    second = PostgresPermissionRecovery(postgres_sessions, "qa")
    async with postgres_sessions.begin() as session:
        await session.execute(
            text("""
            INSERT INTO push_binding_effects (environment, kind, target, desired, applied, version)
            SELECT 'qa', 'dm', 'user' || n, TRUE, TRUE, gen_random_uuid()
            FROM generate_series(1, 5) n
        """)
        )
        await session.execute(
            text("""
            INSERT INTO push_installations (
                environment, installation_id, username, session_id, platform, push_token,
                expires_at, provider, registration_version, updated_at
            ) VALUES ('qa', gen_random_uuid(), 'user5', gen_random_uuid(), 'android',
                      'token5', now() + interval '1 day', 'expo', gen_random_uuid(), now())
        """)
        )

    claims = await gather(first.claim("bindings"), second.claim("bindings"))
    assert sum(claim is not None for claim in claims) == 1
    original = next(claim for claim in claims if claim is not None)
    assert await first.stage(original, limit=2)

    async with postgres_sessions.begin() as session:
        await session.execute(text("UPDATE push_permission_recovery SET lease_until = now()"))

    recovered = await second.claim("bindings")
    assert recovered is not None and recovered.token != original.token
    assert not await first.stage(original, limit=2)
    while await second.stage(recovered, limit=2):
        pass

    assert await first.claim("bindings") is None
    async with postgres_sessions.begin() as session:
        assert (
            await session.scalars(
                text("SELECT username FROM push_binding_dirty_accounts ORDER BY username")
            )
        ).all() == ["user1", "user2", "user3", "user4"]

    membership = await first.claim("memberships")
    assert membership is not None
    assert await first.stage(membership, limit=2)
    assert not await first.stage(membership, limit=2)
    async with postgres_sessions.begin() as session:
        assert (
            await session.scalar(
                text("SELECT count(*) FROM push_binding_dirty_accounts WHERE username = 'user5'")
            )
            == 1
        )


async def test_recovery_includes_unconfirmed_membership_without_a_listener(
    postgres_engine, postgres_sessions
):
    async with postgres_sessions.begin() as session:
        await session.execute(
            text("""
            INSERT INTO push_permission_epochs (environment, assigned, adopted)
            VALUES ('qa', 2, 2)
        """)
        )
        await session.execute(
            text("""
            INSERT INTO push_permission_obligations (environment, event_id, generation, remaining)
            VALUES ('qa', gen_random_uuid(), 2, '{"offline": 42}'),
                   ('qa', gen_random_uuid(), 1, '{"old": 1}')
        """)
        )

    recovery = PostgresPermissionRecovery(postgres_sessions, "qa")
    assert await recovery.stage_window("memberships")
    projection = SqlAlchemyBindingProjection(
        postgres_engine, postgres_sessions, "qa", dm_enabled=True
    )
    account = await projection.reconcile_account()
    assert account is not None and account.username == "offline" and account.needs_memberships
    assert await projection.reconcile_account() is None
    assert await projection.effects(10) == []
