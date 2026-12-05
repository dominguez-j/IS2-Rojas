from dataclasses import dataclass
from time import time
from uuid import UUID, uuid4

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.application.recovery_windows import recovery_window_id

_LEASE_SECONDS = 120

_ACTIVE = """
    SELECT 1 FROM push_delivery_installations i
    WHERE i.environment = :env AND i.username = a.username
      AND i.push_token IS NOT NULL AND NOT i.paused AND i.expires_at > :cutoff
      AND NOT EXISTS (
          SELECT 1 FROM push_session_revocations r
          WHERE r.environment = i.environment AND r.session_id = i.session_id
      )
"""

_CANDIDATES = {
    "bindings": f"""
        SELECT a.username FROM (
            SELECT target AS username FROM push_binding_effects
            WHERE environment = :env AND kind = 'dm' AND desired AND target > :cursor
            UNION
            SELECT username FROM push_binding_server_accounts
            WHERE environment = :env AND username > :cursor
        ) a WHERE NOT EXISTS ({_ACTIVE})
    """,
    "memberships": """
        SELECT a.username FROM (
            SELECT DISTINCT i.username FROM push_delivery_installations i
            WHERE environment = :env AND username > :cursor
              AND push_token IS NOT NULL AND NOT paused AND expires_at > :cutoff
              AND NOT EXISTS (
                  SELECT 1 FROM push_session_revocations r
                  WHERE r.environment = i.environment AND r.session_id = i.session_id
              )
            UNION
            SELECT account.username
            FROM push_permission_obligations o
            CROSS JOIN LATERAL jsonb_object_keys(o.remaining) AS account(username)
            WHERE o.environment = :env AND o.remaining <> '{}'
              AND account.username > :cursor
              AND o.generation = (
                  SELECT adopted FROM push_permission_epochs WHERE environment = :env)
        ) a WHERE NOT EXISTS (
            SELECT 1 FROM push_permission_lookups l
            JOIN push_permission_generations g USING (environment, kind, owner)
            WHERE l.environment = :env AND l.kind = 'memberships' AND l.owner = a.username
              AND l.subject = '' AND l.generation = g.generation AND NOT l.suspect
              AND l.permission_epoch = COALESCE(
                  (SELECT adopted FROM push_permission_epochs WHERE environment = :env), 1)
              AND (l.snapshot_expires_at > :cutoff OR (l.deadline > :cutoff AND l.published))
        )
    """,
}


@dataclass(frozen=True, slots=True)
class RecoveryClaim:
    kind: str
    token: UUID


class PostgresPermissionRecovery:
    def __init__(self, sessions: async_sessionmaker[AsyncSession], environment: str) -> None:
        self._sessions = sessions
        self._environment = environment

    async def claim(self, kind: str) -> RecoveryClaim | None:
        bucket = recovery_window_id(time())
        token = uuid4()
        async with self._sessions.begin() as session:
            result = await session.scalar(
                text("""
                    INSERT INTO push_permission_recovery (
                        environment, kind, bucket, cutoff, token, lease_until
                    ) VALUES (
                        :env, :kind, :bucket, now(),
                        :token, now() + :lease * interval '1 second'
                    )
                    ON CONFLICT (environment, kind) DO UPDATE SET
                        bucket = EXCLUDED.bucket,
                        cursor = CASE WHEN push_permission_recovery.bucket < EXCLUDED.bucket
                                      THEN '' ELSE push_permission_recovery.cursor END,
                        cutoff = CASE WHEN push_permission_recovery.bucket < EXCLUDED.bucket
                                      THEN EXCLUDED.cutoff ELSE push_permission_recovery.cutoff END,
                        completed = FALSE, token = EXCLUDED.token,
                        lease_until = EXCLUDED.lease_until
                    WHERE (push_permission_recovery.bucket < EXCLUDED.bucket
                           OR (push_permission_recovery.bucket = EXCLUDED.bucket
                               AND NOT push_permission_recovery.completed))
                      AND (push_permission_recovery.lease_until IS NULL
                           OR push_permission_recovery.lease_until <= now())
                    RETURNING token
                """),
                {
                    "env": self._environment,
                    "kind": kind,
                    "token": token,
                    "bucket": bucket,
                    "lease": _LEASE_SECONDS,
                },
            )
        return RecoveryClaim(kind, token) if result is not None else None

    async def stage_window(self, kind: str) -> bool | None:
        claim = await self.claim(kind)
        if claim is None:
            return False if await self._busy(kind) else None
        while await self.stage(claim, limit=100):
            pass
        return not await self._busy(kind)

    async def _busy(self, kind: str) -> bool:
        async with self._sessions.begin() as session:
            return bool(
                await session.scalar(
                    text("""
                SELECT NOT completed FROM push_permission_recovery
                WHERE environment = :env AND kind = :kind
            """),
                    {"env": self._environment, "kind": kind},
                )
            )

    async def stage(self, claim: RecoveryClaim, *, limit: int) -> bool:
        params = {"env": self._environment, "kind": claim.kind, "token": claim.token}
        async with self._sessions.begin() as session:
            row = (
                await session.execute(
                    text("""
                SELECT cutoff, cursor FROM push_permission_recovery
                WHERE environment = :env AND kind = :kind AND token = :token
                  AND lease_until > now()
                FOR UPDATE
            """),
                    params,
                )
            ).one_or_none()
            if row is None:
                return False
            cursor = await session.scalar(
                text(f"""
                WITH batch AS (
                    {_CANDIDATES[claim.kind]}
                    ORDER BY username LIMIT :limit
                ), staged AS (
                    INSERT INTO push_binding_dirty_accounts
                        (environment, username, refresh_memberships)
                    SELECT :env, username, :kind = 'memberships' FROM batch
                    ON CONFLICT (environment, username) DO UPDATE SET
                        refresh_memberships = push_binding_dirty_accounts.refresh_memberships
                            OR EXCLUDED.refresh_memberships
                    RETURNING username
                )
                SELECT max(username) FROM staged
            """),
                {**params, "cutoff": row.cutoff, "cursor": row.cursor, "limit": limit},
            )
            if cursor is None and claim.kind == "bindings":
                await session.execute(
                    text("""
                        DELETE FROM push_chat_delivery_attempts
                        WHERE environment = :env
                          AND attempted_at < CAST(:cutoff AS TIMESTAMPTZ) - interval '30 days'
                        """),
                    {"env": self._environment, "cutoff": row.cutoff},
                )
            await session.execute(
                text("""
                UPDATE push_permission_recovery
                SET cursor = COALESCE(:cursor, cursor), completed = :done,
                    token = CASE WHEN :done THEN NULL ELSE token END,
                    lease_until = CASE WHEN :done THEN NULL
                        ELSE now() + :lease * interval '1 second' END
                WHERE environment = :env AND kind = :kind AND token = :token
            """),
                {**params, "cursor": cursor, "done": cursor is None, "lease": _LEASE_SECONDS},
            )
        return cursor is not None
