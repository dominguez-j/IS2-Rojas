from collections.abc import Collection
from typing import Protocol
from uuid import UUID


class ConversationReadStateRepository(Protocol):
    """Posición de lectura del usuario en cada conversación directa."""

    async def find_last_read(
        self, username: str, conversation_ids: Collection[UUID]
    ) -> dict[UUID, int]: ...

    async def advance(self, username: str, conversation_id: UUID, last_read_seq: int) -> None: ...
