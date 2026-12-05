from datetime import datetime
from uuid import UUID

from sqlalchemy import case, func, or_, select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import DmConversationModel, MessageModel
from app.application.model.dm_conversation import (
    DmConversation,
    canonical_pair,
    conversation_id_for,
)
from app.application.model.message import SCOPE_DM


def _to_domain(model: DmConversationModel) -> DmConversation:
    return DmConversation(
        id=model.id,
        user_low=model.user_low,
        user_high=model.user_high,
        created_at=model.created_at,
    )


class SqlAlchemyDmConversationRepository:
    """Implementación PostgreSQL del puerto de conversaciones directas."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def get_or_create(
        self,
        first_username: str,
        second_username: str,
        *,
        created_at: datetime,
    ) -> DmConversation:
        low, high = canonical_pair(first_username, second_username)
        conversation_id = conversation_id_for(low, high)
        statement = (
            insert(DmConversationModel)
            .values(
                id=conversation_id,
                user_low=low,
                user_high=high,
                created_at=created_at,
            )
            .on_conflict_do_nothing(index_elements=[DmConversationModel.id])
        )
        async with self._sessions() as session:
            await session.execute(statement)
            await session.commit()
            model = await session.get(DmConversationModel, conversation_id)
        if model is None:
            raise RuntimeError("La conversación directa no pudo crearse ni recuperarse")
        return _to_domain(model)

    async def find_by_id(self, conversation_id: UUID) -> DmConversation | None:
        async with self._sessions() as session:
            model = await session.get(DmConversationModel, conversation_id)
        return None if model is None else _to_domain(model)

    async def list_for_user(self, username: str) -> list[DmConversation]:
        normalized = username.strip().lower()
        statement = (
            select(DmConversationModel)
            .where(
                or_(
                    DmConversationModel.user_low == normalized,
                    DmConversationModel.user_high == normalized,
                )
            )
            .order_by(DmConversationModel.created_at.desc())
        )
        async with self._sessions() as session:
            models = (await session.scalars(statement)).all()
        return [_to_domain(model) for model in models]

    async def contacts(self, username: str, limit: int) -> list[str]:
        """Con quién tiene DMs el usuario, en el mismo orden que su lista de conversaciones: por el
        último mensaje (sin contar los borrados) y, si no hay mensajes, por la más nueva."""
        normalized = username.strip().lower()
        other = case(
            (DmConversationModel.user_low == normalized, DmConversationModel.user_high),
            else_=DmConversationModel.user_low,
        )
        last_seq = (
            select(func.max(MessageModel.seq))
            .where(
                MessageModel.scope_type == SCOPE_DM,
                MessageModel.scope_id == DmConversationModel.id,
                MessageModel.deleted_at.is_(None),
            )
            .correlate(DmConversationModel)
            .scalar_subquery()
        )
        statement = (
            select(other)
            .where(
                or_(
                    DmConversationModel.user_low == normalized,
                    DmConversationModel.user_high == normalized,
                )
            )
            .order_by(
                func.coalesce(last_seq, 0).desc(),
                DmConversationModel.created_at.desc(),
            )
            .limit(limit)
        )
        async with self._sessions() as session:
            return list((await session.scalars(statement)).all())
