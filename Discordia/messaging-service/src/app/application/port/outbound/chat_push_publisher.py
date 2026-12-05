from typing import Protocol
from uuid import UUID

from app.application.model.message import Message


class ChatPushPublisher(Protocol):
    async def direct_message_created(
        self, message: Message, *, recipient_username: str
    ) -> None: ...

    async def channel_message_created(self, message: Message, *, server_id: UUID) -> None: ...
