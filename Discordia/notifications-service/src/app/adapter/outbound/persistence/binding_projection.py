from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from uuid import UUID, uuid4

from sqlalchemy import func, select, text
from sqlalchemy.ext.asyncio import AsyncEngine, AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.chat_push import active_installations
from app.adapter.outbound.persistence.models import PushDeliveryInstallation
from app.application.port.outbound.binding_projection import AccountBindingWork, BindingEffect


async def mark_account(
    session: AsyncSession, environment: str, username: str, *, refresh_memberships: bool = False
) -> None:
    await session.execute(
        text("""
        INSERT INTO push_binding_dirty_accounts (environment, username, refresh_memberships)
        VALUES (:env, :user, :refresh)
        ON CONFLICT (environment, username) DO UPDATE SET
            refresh_memberships = push_binding_dirty_accounts.refresh_memberships
                OR EXCLUDED.refresh_memberships
    """),
        {"env": environment, "user": username, "refresh": refresh_memberships},
    )


class SqlAlchemyBindingProjection:
    def __init__(
        self,
        engine: AsyncEngine,
        sessions: async_sessionmaker[AsyncSession],
        environment: str,
        *,
        dm_enabled: bool,
    ) -> None:
        self._engine = engine
        self._sessions = sessions
        self._env = {"env": environment}
        self._dm_enabled = dm_enabled

    @asynccontextmanager
    async def guard(self) -> AsyncIterator[bool]:
        # Keep the session lock through broker I/O without keeping a transaction open.
        async with self._engine.connect() as connection:
            locked = await connection.scalar(
                text("SELECT pg_try_advisory_lock(18186, hashtext(:env))"), self._env
            )
            await connection.commit()
            try:
                yield bool(locked)
            finally:
                if locked:
                    try:
                        await connection.execute(
                            text("SELECT pg_advisory_unlock(18186, hashtext(:env))"), self._env
                        )
                        await connection.commit()
                    except BaseException:
                        await connection.invalidate()
                        raise

    async def bootstrap(self) -> None:
        async with self._sessions.begin() as session:
            created = await session.scalar(
                text("""
                INSERT INTO push_binding_projection_environments VALUES (:env)
                ON CONFLICT DO NOTHING RETURNING environment
            """),
                self._env,
            )
            if created is None:
                return
            await session.execute(
                text("""
                INSERT INTO push_binding_dirty_accounts
                SELECT DISTINCT environment, username FROM push_delivery_installations
                WHERE environment = :env
                ON CONFLICT DO NOTHING
            """),
                self._env,
            )
            await session.execute(
                text("""
                INSERT INTO push_binding_effects
                SELECT environment, 'dm', username, TRUE, TRUE, gen_random_uuid()
                FROM push_dm_bindings WHERE environment = :env AND :dm_enabled
                UNION ALL
                SELECT environment, 'server', server_id::text, TRUE, TRUE, gen_random_uuid()
                FROM push_server_bindings WHERE environment = :env
                ON CONFLICT DO NOTHING
            """),
                {**self._env, "dm_enabled": self._dm_enabled},
            )

    async def mark_account(self, username: str, *, refresh_memberships: bool = False) -> None:
        async with self._sessions.begin() as session:
            await mark_account(
                session, self._env["env"], username, refresh_memberships=refresh_memberships
            )

    async def reconcile_account(self) -> AccountBindingWork | None:
        async with self._sessions.begin() as session:
            queued = (
                await session.execute(
                    text("""
                SELECT username, refresh_memberships FROM push_binding_dirty_accounts
                WHERE environment = :env
                ORDER BY username LIMIT 1 FOR UPDATE
            """),
                    self._env,
                )
            ).one_or_none()
            if queued is None:
                return None
            username, refresh_memberships = queued
            params = {**self._env, "user": username}
            active = await session.scalar(
                select(
                    select(1)
                    .where(
                        *active_installations(self._env["env"], func.clock_timestamp()),
                        PushDeliveryInstallation.username == username,
                    )
                    .exists()
                )
            )
            if self._dm_enabled:
                await self._desired(session, "dm", username, bool(active))
            snapshot = (
                await session.scalar(
                    text("""
                SELECT lookup.snapshot FROM push_permission_lookups AS lookup
                JOIN push_permission_generations AS scope USING (environment, kind, owner)
                WHERE lookup.environment = :env AND lookup.owner = :user
                    AND lookup.kind = 'memberships' AND lookup.subject = ''
                    AND lookup.generation = scope.generation AND NOT lookup.suspect
                    AND lookup.snapshot_expires_at > clock_timestamp()
                    AND lookup.permission_epoch = COALESCE(
                        (SELECT adopted FROM push_permission_epochs WHERE environment = :env), 1)
            """),
                    params,
                )
                if active or refresh_memberships
                else []
            )
            if not active or snapshot is not None:
                desired = set(map(UUID, snapshot)) if active and snapshot is not None else set()
                await self._apply_membership_delta(session, username, desired)
            await session.execute(
                text("""
                DELETE FROM push_binding_dirty_accounts
                WHERE environment = :env AND username = :user
            """),
                params,
            )
            return AccountBindingWork(username, snapshot is None)

    async def _apply_membership_delta(
        self, session: AsyncSession, username: str, desired: set[UUID]
    ) -> None:
        params = {**self._env, "user": username}
        previous = set(
            await session.scalars(
                text("""
            SELECT server_id FROM push_binding_server_accounts
            WHERE environment = :env AND username = :user
        """),
                params,
            )
        )
        for server in sorted(desired - previous):
            await session.execute(
                text("""
                INSERT INTO push_binding_server_accounts VALUES (:env, :server, :user)
                ON CONFLICT DO NOTHING
            """),
                {**params, "server": server},
            )
            await self._desired(session, "server", str(server), True)
        for server in sorted(previous - desired):
            await session.execute(
                text("""
                DELETE FROM push_binding_server_accounts
                WHERE environment = :env AND server_id = :server AND username = :user
            """),
                {**params, "server": server},
            )
            still_needed = await session.scalar(
                text("""
                SELECT EXISTS (SELECT 1 FROM push_binding_server_accounts
                    WHERE environment = :env AND server_id = :server)
            """),
                {**self._env, "server": server},
            )
            await self._desired(session, "server", str(server), bool(still_needed))

    async def _desired(self, session: AsyncSession, kind: str, target: str, desired: bool) -> None:
        await session.execute(
            text("""
            INSERT INTO push_binding_effects (environment, kind, target, desired, applied, version)
            VALUES (:env, :kind, :target, :desired, FALSE, :version)
            ON CONFLICT (environment, kind, target) DO UPDATE
            SET desired = EXCLUDED.desired, version = EXCLUDED.version
            WHERE push_binding_effects.desired IS DISTINCT FROM EXCLUDED.desired
        """),
            {**self._env, "kind": kind, "target": target, "desired": desired, "version": uuid4()},
        )

    async def effects(self, limit: int) -> list[BindingEffect]:
        async with self._sessions.begin() as session:
            rows = await session.execute(
                text("""
                SELECT kind, target, desired, version FROM push_binding_effects
                WHERE environment = :env AND applied IS DISTINCT FROM desired
                ORDER BY kind, target LIMIT :limit
            """),
                {**self._env, "limit": limit},
            )
            return [BindingEffect(*row) for row in rows]

    async def confirm_effect(self, effect: BindingEffect) -> None:
        async with self._sessions.begin() as session:
            await session.execute(
                text("""
                UPDATE push_binding_effects
                SET applied = CASE WHEN version = :version THEN CAST(:desired AS BOOLEAN)
                               ELSE NULL END
                WHERE environment = :env AND kind = :kind AND target = :target
            """),
                {
                    **self._env,
                    "kind": effect.kind,
                    "target": effect.target,
                    "desired": effect.desired,
                    "version": effect.version,
                },
            )
