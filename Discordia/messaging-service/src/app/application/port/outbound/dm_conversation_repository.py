from datetime import datetime
from typing import Protocol
from uuid import UUID

from app.application.model.dm_conversation import DmConversation


class DmConversationRepository(Protocol):
    """Persistencia de conversaciones directas."""

    async def get_or_create(
        self,
        first_username: str,
        second_username: str,
        *,
        created_at: datetime,
    ) -> DmConversation: ...

    async def find_by_id(self, conversation_id: UUID) -> DmConversation | None: ...

    async def list_for_user(self, username: str) -> list[DmConversation]: ...
