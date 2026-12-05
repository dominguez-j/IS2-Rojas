from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.application.model.dm_conversation import DmConversationSummary
from app.application.model.message import Message, MessagePage, MessageSearchPage


@dataclass(frozen=True, slots=True)
class SendDirectMessageCommand:
    author_username: str
    recipient_username: str
    content: str
    nonce: UUID
    attachment_upload_id: UUID | None = None


@dataclass(frozen=True, slots=True)
class ListDirectMessageHistoryCommand:
    conversation_id: UUID
    username: str
    before: int | None = None
    after: int | None = None
    limit: int | None = None


@dataclass(frozen=True, slots=True)
class SearchDirectMessagesCommand:
    conversation_id: UUID
    username: str
    query: str | None = None
    author: str | None = None
    limit: int | None = None
    offset: int = 0


@dataclass(frozen=True, slots=True)
class MarkConversationReadCommand:
    conversation_id: UUID
    username: str
    last_read_seq: int


@dataclass(frozen=True, slots=True)
class EditDirectMessageCommand:
    message_id: UUID
    username: str
    content: str


@dataclass(frozen=True, slots=True)
class DeleteDirectMessageCommand:
    message_id: UUID
    username: str


class SendDirectMessage(Protocol):
    async def execute(self, command: SendDirectMessageCommand) -> Message: ...


class ListConversations(Protocol):
    async def execute(self, username: str) -> list[DmConversationSummary]: ...


class ListDirectMessageHistory(Protocol):
    async def execute(self, command: ListDirectMessageHistoryCommand) -> MessagePage: ...


class SearchDirectMessages(Protocol):
    async def execute(self, command: SearchDirectMessagesCommand) -> MessageSearchPage: ...


class MarkConversationRead(Protocol):
    async def execute(self, command: MarkConversationReadCommand) -> None: ...


class EditDirectMessage(Protocol):
    async def execute(self, command: EditDirectMessageCommand) -> Message: ...


class DeleteDirectMessage(Protocol):
    async def execute(self, command: DeleteDirectMessageCommand) -> Message: ...
