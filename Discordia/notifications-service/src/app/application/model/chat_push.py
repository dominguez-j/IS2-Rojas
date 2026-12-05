from dataclasses import dataclass, field
from datetime import datetime
from uuid import UUID


@dataclass(frozen=True, slots=True)
class DirectMessagePush:
    message_id: UUID
    conversation_id: UUID
    author_username: str
    recipient_username: str
    content_slice: str = field(repr=False)


@dataclass(frozen=True, slots=True)
class ChannelMessagePush:
    message_id: UUID
    server_id: UUID
    channel_id: UUID
    author_username: str
    content_slice: str = field(repr=False)


@dataclass(frozen=True, slots=True)
class PushRecipient:
    username: str
    environment: str
    alias: str | None = None


@dataclass(frozen=True, slots=True)
class PushMute:
    muted_until: datetime | None
