from dataclasses import dataclass
from datetime import datetime, timedelta
from uuid import UUID, uuid4

from sqlalchemy import func, select, text, update
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import MessageModel
from app.adapter.outbound.persistence.models import PreparedMessageAttachmentModel as Row

BATCH_SIZE = 20


@dataclass(frozen=True, slots=True)
class ConfirmationReplayClaim:
    upload_id: UUID
    replay_token: UUID
    eligible_at: datetime


class SqlAttachmentReplayRepository:
    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def start_window(self) -> tuple[datetime | None, datetime]:
        async with self._sessions.begin() as session:
            result = await session.execute(
                text("""
                    UPDATE attachment_replay_window
                    SET next_run_at = statement_timestamp() + interval '12 hours'
                    WHERE id AND next_run_at <= statement_timestamp()
                    RETURNING statement_timestamp() AS cutoff, next_run_at
                    """)
            )
            window = result.one_or_none()
            if window is not None:
                return window.cutoff, window.next_run_at
            following = (
                await session.execute(
                    text("SELECT next_run_at FROM attachment_replay_window WHERE id")
                )
            ).scalar_one()
            return None, following

    async def claim_confirmations(self, cutoff: datetime) -> list[ConfirmationReplayClaim]:
        visible = (
            select(MessageModel.id)
            .where(
                MessageModel.attachment_upload_id == Row.upload_id,
                MessageModel.deleted_at.is_(None),
            )
            .exists()
        )
        candidates = (
            select(Row.upload_id, Row.replay_after)
            .where(
                Row.replay_after <= cutoff,
                Row.consumed.is_(True),
                Row.cleanup_closed.is_(False),
                Row.replay_closed.is_(False),
                Row.confirmed_generation.is_(None),
                visible,
            )
            .order_by(Row.replay_after, Row.upload_id)
            .limit(BATCH_SIZE)
            .with_for_update(skip_locked=True)
            .cte("candidates")
        )
        async with self._sessions.begin() as session:
            rows = await session.execute(
                update(Row)
                .where(Row.upload_id == candidates.c.upload_id)
                .values(
                    replay_token=uuid4(),
                    replay_after=func.statement_timestamp() + text("interval '5 minutes'"),
                )
                .returning(Row.upload_id, Row.replay_token, candidates.c.replay_after)
            )
            return [ConfirmationReplayClaim(*row) for row in rows]

    async def mark_requested(self, row: ConfirmationReplayClaim, cutoff: datetime) -> None:
        async with self._sessions.begin() as session:
            await session.execute(
                update(Row)
                .where(Row.upload_id == row.upload_id, Row.replay_token == row.replay_token)
                .values(
                    replay_token=None,
                    replay_after=cutoff + timedelta(hours=12),
                )
            )

    async def mark_closed(self, upload_id: UUID) -> None:
        async with self._sessions.begin() as session:
            await session.execute(
                update(Row)
                .where(
                    Row.upload_id == upload_id,
                    Row.confirmed_generation.is_(None),
                    Row.replay_closed.is_(False),
                )
                .values(replay_closed=True, replay_token=None)
            )
