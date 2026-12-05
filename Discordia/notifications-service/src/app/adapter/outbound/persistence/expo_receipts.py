from collections.abc import AsyncIterator, Callable
from contextlib import asynccontextmanager
from datetime import datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.push_destination_invalidation import (
    invalidate_push_generation,
)
from app.application.port.outbound.expo_receipts import (
    ExpoReceiptClaim,
    ExpoReceiptDispatch,
    ExpoReceiptResolution,
    ExpoReceiptTask,
)
from app.application.port.outbound.push_installation_repository import InstallationStoreUnavailable

_LEASE = timedelta(minutes=2)
_RECOVERY_GRACE = timedelta(minutes=2)
# LavinMQ rounds message expiry to 100 ms.
_BROKER_CLOCK_TOLERANCE = timedelta(milliseconds=100)

_DISPATCHABLE = """
    outcome IS NULL AND attempts < 5 AND expires_at > :now
    AND (dispatch_until IS NULL OR dispatch_until <= :now)
    AND (lease_until IS NULL OR lease_until <= :now)
"""

# Every transition after external I/O is fenced by both token and expiry.
_LIVE_CLAIM = """
    environment = :env AND task_id = :id AND lease_token = :token
    AND lease_until > :now AND outcome IS NULL
"""


class SqlAlchemyExpoReceiptStore:
    def __init__(
        self,
        sessions: async_sessionmaker[AsyncSession],
        environment: str,
        *,
        bindings_changed: Callable[[], None],
    ) -> None:
        self._sessions = sessions
        self._environment = environment
        self._bindings_changed = bindings_changed

    @asynccontextmanager
    async def _transaction(self) -> AsyncIterator[AsyncSession]:
        try:
            async with self._sessions.begin() as session:
                yield session
        except SQLAlchemyError as error:
            raise InstallationStoreUnavailable from error

    async def stage(self, task: ExpoReceiptTask) -> UUID | None:
        # A pending row with no published_at is also the durable dispatch intent.
        async with self._transaction() as session:
            return await session.scalar(
                text("""
                    INSERT INTO expo_receipt_tasks (
                        environment, ticket_id, destination_id, generation,
                        next_attempt_at, expires_at
                    ) VALUES (:env, :ticket, :destination, :generation, :next, :expires)
                    ON CONFLICT (environment, ticket_id) DO NOTHING
                    RETURNING task_id
                    """),
                {
                    "env": self._environment,
                    "ticket": task.ticket_id,
                    "destination": task.destination_id,
                    "generation": task.generation,
                    "next": task.next_attempt_at,
                    "expires": task.expires_at,
                },
            )

    async def claim(self, task_id: UUID, attempt: int, now: datetime) -> ExpoReceiptClaim | None:
        token = uuid4()
        async with self._transaction() as session:
            row = (
                await session.execute(
                    text("""
                        UPDATE expo_receipt_tasks
                        SET attempts = :attempt, lease_token = :token, lease_until = :lease
                        WHERE environment = :env AND task_id = :id AND outcome IS NULL
                          AND attempts < 5 AND attempts + 1 = :attempt
                          AND next_attempt_at <= :ready_by AND expires_at > :now
                          AND (lease_until IS NULL OR lease_until <= :now)
                        RETURNING ticket_id, expires_at
                        """),
                    {
                        "env": self._environment,
                        "id": task_id,
                        "attempt": attempt,
                        "token": token,
                        "lease": now + _LEASE,
                        "now": now,
                        "ready_by": now + _BROKER_CLOCK_TOLERANCE,
                    },
                )
            ).one_or_none()
        if row is None:
            return None
        return ExpoReceiptClaim(task_id, row.ticket_id, token, attempt, row.expires_at)

    def _claim_params(self, claim: ExpoReceiptClaim, now: datetime) -> dict[str, object]:
        return {"env": self._environment, "id": claim.task_id, "token": claim.token, "now": now}

    async def reschedule(
        self, claim: ExpoReceiptClaim, next_attempt_at: datetime, now: datetime
    ) -> bool:
        async with self._transaction() as session:
            updated = await session.scalar(
                text(f"""
                    UPDATE expo_receipt_tasks
                    SET next_attempt_at = :next, published_at = NULL,
                        dispatch_token = NULL, dispatch_until = NULL,
                        lease_token = NULL, lease_until = NULL
                    WHERE {_LIVE_CLAIM} AND :next < expires_at
                    RETURNING task_id
                    """),
                {**self._claim_params(claim, now), "next": next_attempt_at},
            )
        return updated is not None

    async def finish(
        self, claim: ExpoReceiptClaim, outcome: ExpoReceiptResolution, now: datetime
    ) -> bool:
        invalidated = False
        async with self._transaction() as session:
            row = (
                await session.execute(
                    text(f"""
                        UPDATE expo_receipt_tasks
                        SET outcome = :outcome, lease_token = NULL, lease_until = NULL,
                            dispatch_token = NULL, dispatch_until = NULL
                        WHERE {_LIVE_CLAIM}
                        RETURNING destination_id, generation
                        """),
                    {**self._claim_params(claim, now), "outcome": outcome},
                )
            ).one_or_none()
            if row is not None and outcome == "device_not_registered":
                invalidated = await invalidate_push_generation(
                    session, self._environment, row.destination_id, row.generation, "expo", now
                )
        if invalidated:
            self._bindings_changed()
        return row is not None

    async def claim_dispatch(
        self, task_id: UUID, now: datetime, *, recovery: bool
    ) -> ExpoReceiptDispatch | None:
        token = uuid4()
        async with self._transaction() as session:
            row = (
                await session.execute(
                    text(f"""
                        UPDATE expo_receipt_tasks
                        SET dispatch_token = :token, dispatch_until = :until
                        WHERE environment = :env AND task_id = :id AND {_DISPATCHABLE}
                          AND (
                            (published_at IS NULL AND (lease_until IS NULL OR :recovery))
                            OR (:recovery AND next_attempt_at <= :overdue
                                AND published_at <= :overdue)
                          )
                        RETURNING attempts + 1 AS attempt, next_attempt_at
                        """),
                    {
                        "env": self._environment,
                        "id": task_id,
                        "token": token,
                        "until": now + _LEASE,
                        "now": now,
                        "overdue": now - _RECOVERY_GRACE,
                        "recovery": recovery,
                    },
                )
            ).one_or_none()
        if row is None:
            return None
        return ExpoReceiptDispatch(task_id, row.attempt, row.next_attempt_at, token)

    async def confirm_dispatch(self, dispatch: ExpoReceiptDispatch, now: datetime) -> None:
        await self._finish_dispatch(dispatch, now)

    async def release_dispatch(self, dispatch: ExpoReceiptDispatch) -> None:
        await self._finish_dispatch(dispatch, None)

    async def _finish_dispatch(
        self, dispatch: ExpoReceiptDispatch, published_at: datetime | None
    ) -> None:
        async with self._transaction() as session:
            await session.execute(
                text("""
                    UPDATE expo_receipt_tasks
                    SET published_at = COALESCE(:published, published_at),
                        dispatch_token = NULL, dispatch_until = NULL
                    WHERE environment = :env AND task_id = :id AND dispatch_token = :token
                    """),
                {
                    "env": self._environment,
                    "id": dispatch.task_id,
                    "token": dispatch.token,
                    "published": published_at,
                },
            )

    async def recovery_candidates(
        self, now: datetime, after: UUID | None, limit: int
    ) -> list[UUID]:
        async with self._transaction() as session:
            rows = await session.scalars(
                text(f"""
                    SELECT task_id FROM expo_receipt_tasks
                    WHERE environment = :env AND {_DISPATCHABLE}
                      AND (CAST(:after AS UUID) IS NULL OR task_id > :after)
                      AND (
                          published_at IS NULL
                          OR (next_attempt_at <= :overdue AND published_at <= :overdue)
                      )
                    ORDER BY task_id LIMIT :limit
                    """),
                {
                    "env": self._environment,
                    "now": now,
                    "after": after,
                    "limit": limit,
                    "overdue": now - _RECOVERY_GRACE,
                },
            )
            return list(rows)

    async def close_unrecoverable(self, now: datetime) -> list[UUID]:
        async with self._transaction() as session:
            await session.execute(
                text("""
                    DELETE FROM expo_receipt_tasks
                    WHERE environment = :env AND expires_at <= :now
                      AND (lease_until IS NULL OR lease_until <= :now)
                    """),
                {"env": self._environment, "now": now},
            )
            exhausted = await session.scalars(
                text("""
                    UPDATE expo_receipt_tasks
                    SET outcome = 'exhausted', lease_token = NULL, lease_until = NULL,
                        dispatch_token = NULL, dispatch_until = NULL
                    WHERE environment = :env AND outcome IS NULL AND attempts = 5
                      AND lease_until <= :now
                    RETURNING task_id
                    """),
                {"env": self._environment, "now": now},
            )
            return list(exhausted)
