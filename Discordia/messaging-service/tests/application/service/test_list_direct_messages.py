from uuid import uuid4

import pytest

from app.application.errors import (
    ConversationNotFoundError,
    InvalidHistoryQueryError,
    InvalidReadStateError,
)
from app.application.port.inbound.direct_messages import (
    ListDirectMessageHistoryCommand,
    MarkConversationReadCommand,
)
from app.application.service.list_direct_messages import (
    ListConversationsService,
    ListDirectMessageHistoryService,
    MarkConversationReadService,
)
from tests.support import (
    FakeConversationReadStateRepository,
    FakeDmConversationRepository,
    FakeMessageRepository,
    stored_dm_message,
)


@pytest.mark.asyncio
async def test_lists_conversations_with_last_message_and_unread_counts() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    read_states = FakeConversationReadStateRepository()

    first = conversations.seed("lucia", "mateo")
    second = conversations.seed("lucia", "nico")
    repository.seed(
        stored_dm_message(seq=1, conversation_id=first.id, author="lucia"),
        stored_dm_message(seq=2, conversation_id=second.id, author="nico"),
        stored_dm_message(seq=3, conversation_id=second.id, author="nico", content="último"),
    )
    read_states.positions[("lucia", first.id)] = 1
    read_states.positions[("lucia", second.id)] = 1

    summaries = await ListConversationsService(conversations, repository, read_states).execute(
        "lucia"
    )

    assert [summary.other_username for summary in summaries] == ["nico", "mateo"]
    assert summaries[0].last_message is not None
    assert summaries[0].last_message.content == "último"
    assert summaries[0].last_seq == 3
    assert summaries[0].unread_count == 2
    assert summaries[0].has_unread is True
    assert summaries[1].unread_count == 0


@pytest.mark.asyncio
async def test_lists_no_conversations_for_an_unknown_user() -> None:
    summaries = await ListConversationsService(
        FakeDmConversationRepository(),
        FakeMessageRepository(),
        FakeConversationReadStateRepository(),
    ).execute("lucia")

    assert summaries == []


@pytest.mark.asyncio
async def test_history_is_paginated_and_only_for_participants() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    repository.seed(
        *(stored_dm_message(seq=seq, conversation_id=conversation.id) for seq in range(1, 4))
    )
    service = ListDirectMessageHistoryService(
        conversations, repository, default_limit=50, max_limit=100
    )

    page = await service.execute(
        ListDirectMessageHistoryCommand(conversation.id, "mateo", before=3, limit=1)
    )

    assert page.items[0].seq == 2
    with pytest.raises(ConversationNotFoundError):
        await service.execute(ListDirectMessageHistoryCommand(conversation.id, "nico"))


@pytest.mark.asyncio
async def test_history_rejects_invalid_cursors_and_limits() -> None:
    service = ListDirectMessageHistoryService(
        FakeDmConversationRepository(), FakeMessageRepository(), default_limit=50, max_limit=10
    )
    conversation_id = uuid4()

    with pytest.raises(InvalidHistoryQueryError):
        await service.execute(
            ListDirectMessageHistoryCommand(conversation_id, "lucia", before=1, after=1)
        )
    with pytest.raises(InvalidHistoryQueryError):
        await service.execute(ListDirectMessageHistoryCommand(conversation_id, "lucia", limit=11))


@pytest.mark.asyncio
async def test_mark_read_clamps_to_the_last_message() -> None:
    repository = FakeMessageRepository()
    conversations = FakeDmConversationRepository()
    read_states = FakeConversationReadStateRepository()
    conversation = conversations.seed("lucia", "mateo")
    repository.seed(stored_dm_message(seq=4, conversation_id=conversation.id))
    service = MarkConversationReadService(conversations, repository, read_states)

    await service.execute(MarkConversationReadCommand(conversation.id, "lucia", 99))

    assert read_states.positions[("lucia", conversation.id)] == 4


@pytest.mark.asyncio
async def test_mark_read_rejects_negative_positions_and_foreign_conversations() -> None:
    conversations = FakeDmConversationRepository()
    conversation = conversations.seed("lucia", "mateo")
    service = MarkConversationReadService(
        conversations,
        FakeMessageRepository(),
        FakeConversationReadStateRepository(),
    )

    with pytest.raises(InvalidReadStateError):
        await service.execute(MarkConversationReadCommand(conversation.id, "lucia", -1))
    with pytest.raises(ConversationNotFoundError):
        await service.execute(MarkConversationReadCommand(conversation.id, "nico", 1))
