from datetime import UTC, datetime
from uuid import UUID

import pytest

from app.application.errors import ConversationNotFoundError, InvalidSearchQueryError
from app.application.port.inbound.direct_messages import SearchDirectMessagesCommand
from app.application.service.search_direct_messages import SearchDirectMessagesService
from tests.support import (
    FakeDmConversationRepository,
    FakeMessageRepository,
    stored_dm_message,
)


def _service(
    repository: FakeMessageRepository,
    conversations: FakeDmConversationRepository,
    *,
    default_limit: int = 20,
    max_limit: int = 50,
) -> SearchDirectMessagesService:
    return SearchDirectMessagesService(
        repository,
        conversations,
        default_limit=default_limit,
        max_limit=max_limit,
    )


def _command(conversation_id: UUID, **overrides: object) -> SearchDirectMessagesCommand:
    values: dict[str, object] = {
        "conversation_id": conversation_id,
        "username": "lucia",
        "query": "hola",
    }
    values.update(overrides)
    return SearchDirectMessagesCommand(**values)


def _seeded() -> tuple[FakeMessageRepository, FakeDmConversationRepository, UUID, UUID]:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    own = conversations.seed("lucia", "mateo")
    other = conversations.seed("lucia", "nico")
    repository.seed(
        stored_dm_message(
            seq=1,
            conversation_id=own.id,
            author="mateo",
            content="Hola Lucía",
        ),
        stored_dm_message(
            seq=2,
            conversation_id=own.id,
            author="lucia",
            content="hola de nuevo",
        ),
        stored_dm_message(
            seq=3,
            conversation_id=own.id,
            author="mateo",
            content="otra cosa",
        ),
        stored_dm_message(
            seq=4,
            conversation_id=other.id,
            author="nico",
            content="hola desde otra conversación",
        ),
        stored_dm_message(
            seq=5,
            conversation_id=own.id,
            author="mateo",
            content="hola borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    return repository, conversations, own.id, other.id


@pytest.mark.asyncio
async def test_searches_only_the_requested_conversation() -> None:
    repository, conversations, own_id, _ = _seeded()

    page = await _service(repository, conversations).execute(_command(own_id))

    assert [message.seq for message in page.items] == [2, 1]
    assert page.total == 2
    assert {message.scope_id for message in page.items} == {own_id}


@pytest.mark.asyncio
async def test_filters_by_author_and_paginates() -> None:
    repository, conversations, own_id, _ = _seeded()

    page = await _service(repository, conversations, default_limit=1).execute(
        _command(own_id, author="mateo")
    )

    assert [message.seq for message in page.items] == [1]
    assert page.total == 1


@pytest.mark.asyncio
async def test_rejects_non_participants_and_requires_a_query_or_author() -> None:
    repository, conversations, own_id, _ = _seeded()
    service = _service(repository, conversations)

    with pytest.raises(ConversationNotFoundError):
        await service.execute(_command(own_id, username="nico"))

    with pytest.raises(InvalidSearchQueryError):
        await service.execute(_command(own_id, query="   ", author=""))
