from collections.abc import Collection
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import ConversationReadStateModel


class SqlAlchemyConversationReadStateRepository:
    """Implementación PostgreSQL de las posiciones de lectura en DMs."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def find_last_read(
        self, username: str, conversation_ids: Collection[UUID]
    ) -> dict[UUID, int]:
        if not conversation_ids:
            return {}
        statement = select(
            ConversationReadStateModel.conversation_id,
            ConversationReadStateModel.last_read_seq,
        ).where(
            ConversationReadStateModel.username == username,
            ConversationReadStateModel.conversation_id.in_(conversation_ids),
        )
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return {conversation_id: last_read_seq for conversation_id, last_read_seq in rows}

    async def advance(self, username: str, conversation_id: UUID, last_read_seq: int) -> None:
        insert_statement = insert(ConversationReadStateModel).values(
            username=username,
            conversation_id=conversation_id,
            last_read_seq=last_read_seq,
        )
        statement = insert_statement.on_conflict_do_update(
            index_elements=[
                ConversationReadStateModel.username,
                ConversationReadStateModel.conversation_id,
            ],
            set_={
                "last_read_seq": func.greatest(
                    ConversationReadStateModel.last_read_seq,
                    insert_statement.excluded.last_read_seq,
                ),
                "updated_at": func.now(),
            },
        )
        async with self._sessions() as session:
            await session.execute(statement)
            await session.commit()
