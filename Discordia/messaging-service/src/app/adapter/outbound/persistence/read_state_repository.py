from collections.abc import Collection, Mapping
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import ChannelReadStateModel


class SqlAlchemyReadStateRepository:
    """Implementación PostgreSQL del puerto de posiciones de lectura."""

    def __init__(self, sessions: async_sessionmaker[AsyncSession]) -> None:
        self._sessions = sessions

    async def find_last_read(self, username: str, channel_ids: Collection[UUID]) -> dict[UUID, int]:
        if not channel_ids:
            return {}
        statement = select(
            ChannelReadStateModel.channel_id, ChannelReadStateModel.last_read_seq
        ).where(
            ChannelReadStateModel.username == username,
            ChannelReadStateModel.channel_id.in_(channel_ids),
        )
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return {channel_id: last_read_seq for channel_id, last_read_seq in rows}

    async def advance(self, username: str, channel_id: UUID, last_read_seq: int) -> None:
        await self.advance_many(username, {channel_id: last_read_seq})

    async def advance_many(self, username: str, positions: Mapping[UUID, int]) -> None:
        if not positions:
            return
        statement = insert(ChannelReadStateModel).values(
            [
                {"username": username, "channel_id": channel_id, "last_read_seq": last_read_seq}
                for channel_id, last_read_seq in positions.items()
            ]
        )
        statement = statement.on_conflict_do_update(
            index_elements=[ChannelReadStateModel.username, ChannelReadStateModel.channel_id],
            set_={
                "last_read_seq": func.greatest(
                    ChannelReadStateModel.last_read_seq, statement.excluded.last_read_seq
                ),
                "updated_at": func.now(),
            },
        )
        async with self._sessions() as session:
            await session.execute(statement)
            await session.commit()
