"""Pruebas de integración de las conversaciones directas contra PostgreSQL.

Se saltan si la base configurada no está disponible (por ejemplo, sin `docker compose up`).
En CI el servicio PostgreSQL del workflow las ejecuta.
"""

from collections.abc import AsyncIterator
from datetime import UTC, datetime
from uuid import uuid4

import pytest
from sqlalchemy import delete, or_, text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine

from app.adapter.outbound.persistence.conversation_read_state_repository import (
    SqlAlchemyConversationReadStateRepository,
)
from app.adapter.outbound.persistence.dm_conversation_repository import (
    SqlAlchemyDmConversationRepository,
)
from app.adapter.outbound.persistence.message_repository import SqlAlchemyMessageRepository
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.models import (
    ConversationReadStateModel,
    DmConversationModel,
    MessageModel,
)
from app.application.model.dm_conversation import conversation_id_for
from app.application.model.message import SCOPE_DM, Message
from app.core.config import settings
from app.core.database import async_database_url

LUCIA = "dm-test-lucia"
MATEO = "dm-test-mateo"
NICO = "dm-test-nico"
IVO = "dm-test-ivo"


@pytest.fixture
async def sessions() -> AsyncIterator[async_sessionmaker[AsyncSession]]:
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
    except Exception:
        await engine.dispose()
        pytest.skip("PostgreSQL no disponible")

    await run_migrations(engine, settings.migration_path)
    yield async_sessionmaker(engine, expire_on_commit=False)

    async with engine.begin() as connection:
        await connection.execute(
            delete(ConversationReadStateModel).where(
                ConversationReadStateModel.username.in_([LUCIA, MATEO, NICO, IVO])
            )
        )
        await connection.execute(
            delete(MessageModel).where(MessageModel.author_username.in_([LUCIA, MATEO, NICO, IVO]))
        )
        await connection.execute(
            delete(DmConversationModel).where(
                or_(
                    DmConversationModel.user_low.in_([LUCIA, MATEO, NICO, IVO]),
                    DmConversationModel.user_high.in_([LUCIA, MATEO, NICO, IVO]),
                )
            )
        )
    await engine.dispose()


@pytest.mark.asyncio
async def test_get_or_create_normalizes_the_pair_and_is_idempotent(
    sessions: async_sessionmaker[AsyncSession],
) -> None:
    repository = SqlAlchemyDmConversationRepository(sessions)
    created_at = datetime.now(UTC)

    first = await repository.get_or_create(LUCIA, MATEO, created_at=created_at)
    second = await repository.get_or_create(MATEO.upper(), LUCIA.upper(), created_at=created_at)

    assert first.id == second.id == conversation_id_for(LUCIA, MATEO)
    assert first.user_low == LUCIA
    assert first.user_high == MATEO
    assert await repository.find_by_id(first.id) == first


@pytest.mark.asyncio
async def test_list_for_user_returns_both_conversations(
    sessions: async_sessionmaker[AsyncSession],
) -> None:
    repository = SqlAlchemyDmConversationRepository(sessions)
    created_at = datetime.now(UTC)
    with_mateo = await repository.get_or_create(LUCIA, MATEO, created_at=created_at)
    with_nico = await repository.get_or_create(LUCIA, NICO, created_at=created_at)

    conversations = await repository.list_for_user(LUCIA.upper())

    assert {conversation.id for conversation in conversations} == {with_mateo.id, with_nico.id}
    assert await repository.list_for_user("fantasma") == []


@pytest.mark.asyncio
async def test_contacts_follow_the_conversation_list_order(
    sessions: async_sessionmaker[AsyncSession],
) -> None:
    repository = SqlAlchemyDmConversationRepository(sessions)
    messages = SqlAlchemyMessageRepository(sessions)
    older = await repository.get_or_create(
        LUCIA, MATEO, created_at=datetime(2026, 1, 1, tzinfo=UTC)
    )
    await repository.get_or_create(NICO, LUCIA, created_at=datetime(2026, 2, 1, tzinfo=UTC))
    third = IVO
    await repository.get_or_create(LUCIA, third, created_at=datetime(2026, 3, 1, tzinfo=UTC))

    # Sin mensajes manda la conversación más nueva; con mensajes, el último mensaje.
    assert await repository.contacts(LUCIA.upper(), 10) == [third, NICO, MATEO]
    await messages.save(
        Message(
            id=uuid4(),
            scope_type=SCOPE_DM,
            scope_id=older.id,
            author_username=MATEO,
            content="hola",
            created_at=datetime(2026, 4, 1, tzinfo=UTC),
            nonce=uuid4(),
        )
    )
    assert await repository.contacts(LUCIA, 10) == [MATEO, third, NICO]
    assert await repository.contacts(LUCIA, 1) == [MATEO]
    assert await repository.contacts("fantasma", 10) == []


@pytest.mark.asyncio
async def test_advance_only_moves_the_read_position_forward(
    sessions: async_sessionmaker[AsyncSession],
) -> None:
    conversations = SqlAlchemyDmConversationRepository(sessions)
    read_states = SqlAlchemyConversationReadStateRepository(sessions)
    conversation = await conversations.get_or_create(
        LUCIA,
        MATEO,
        created_at=datetime.now(UTC),
    )

    await read_states.advance(LUCIA, conversation.id, 5)
    await read_states.advance(LUCIA, conversation.id, 3)

    assert await read_states.find_last_read(LUCIA, [conversation.id]) == {conversation.id: 5}
    assert await read_states.find_last_read(MATEO, [conversation.id]) == {}
    assert await read_states.find_last_read(LUCIA, [uuid4()]) == {}
