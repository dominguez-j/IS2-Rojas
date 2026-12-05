from datetime import datetime
from uuid import UUID, uuid4

from sqlalchemy import func, select, text, update
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import AttachmentDeletionModel as Row


class SqlAttachmentDeletionRepository:
    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def claim(
        self, message_id: UUID | None, cutoff: datetime | None, *, confirmed: bool | None = None
    ) -> list[Row]:
        candidates = select(Row.deletion_id).where(
            Row.result.is_(None), Row.next_attempt_at <= (cutoff or func.statement_timestamp())
        )
        if message_id is not None:
            candidates = candidates.where(Row.message_id == message_id)
        if confirmed is True:
            candidates = candidates.where(Row.confirmed_at.is_not(None))
        elif confirmed is False:
            candidates = candidates.where(Row.confirmed_at.is_(None))
        candidates = candidates.order_by(Row.next_attempt_at, Row.deletion_id).limit(20)
        async with self._sessions.begin() as session:
            rows = await session.scalars(
                update(Row)
                .where(Row.deletion_id.in_(candidates.with_for_update(skip_locked=True)))
                .values(
                    dispatch_token=uuid4(),
                    next_attempt_at=func.statement_timestamp() + text("interval '5 minutes'"),
                )
                .returning(Row)
            )
            return list(rows)

    async def confirm(self, row: Row) -> None:
        async with self._sessions.begin() as session:
            await session.execute(
                update(Row)
                .where(
                    Row.deletion_id == row.deletion_id,
                    Row.dispatch_token == row.dispatch_token,
                    Row.result.is_(None),
                )
                .values(
                    confirmed_at=func.coalesce(Row.confirmed_at, func.statement_timestamp()),
                    dispatch_token=None,
                )
            )

    async def accept_result(self, deletion_id: UUID, upload_id: UUID, result: str) -> bool:
        async with self._sessions.begin() as session:
            return (
                await session.scalar(
                    update(Row)
                    .where(
                        Row.deletion_id == deletion_id,
                        Row.upload_id == upload_id,
                        Row.result.is_(None),
                    )
                    .values(result=result, dispatch_token=None)
                    .returning(Row.deletion_id)
                )
                is not None
            )

    async def start_week(self) -> tuple[datetime | None, datetime]:
        async with self._sessions.begin() as session:
            now = await session.scalar(select(func.statement_timestamp()))
            following = await session.scalar(
                text("""
                UPDATE attachment_deletion_recovery
                SET next_run_at = statement_timestamp() + interval '7 days'
                WHERE id AND next_run_at <= statement_timestamp() RETURNING next_run_at
                """)
            )
            if following is not None:
                return now, following
            return None, await session.scalar(
                text("SELECT next_run_at FROM attachment_deletion_recovery WHERE id")
            )
