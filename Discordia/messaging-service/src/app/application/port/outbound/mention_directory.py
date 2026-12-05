from typing import Protocol
from uuid import UUID

from app.application.model.mentions import MentionDirectory


class MentionDirectoryPort(Protocol):
    """Directorio de menciones de un canal, resuelto por Server Service."""

    async def mention_targets(self, channel_id: UUID, username: str) -> MentionDirectory:
        """Miembros visibles, roles mencionables y permiso para `@everyone`."""
        ...
