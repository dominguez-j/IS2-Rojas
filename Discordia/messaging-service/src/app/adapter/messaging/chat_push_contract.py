from typing import Annotated, Literal
from uuid import UUID

from pydantic import AwareDatetime, BaseModel, ConfigDict, StringConstraints
from pydantic.alias_generators import to_camel

from app.application.model.notification import Username

CONTENT_SLICE_LIMIT = 40


class _MessageCreated(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    event_id: UUID
    message_id: UUID
    occurred_at: AwareDatetime
    author_username: Username
    content_slice: Annotated[str, StringConstraints(max_length=CONTENT_SLICE_LIMIT)]


class DirectMessagePushCreated(_MessageCreated):
    scope: Literal["dm"] = "dm"
    conversation_id: UUID
    recipient_username: Username


class ChannelMessagePushCreated(_MessageCreated):
    scope: Literal["channel"] = "channel"
    server_id: UUID
    channel_id: UUID
