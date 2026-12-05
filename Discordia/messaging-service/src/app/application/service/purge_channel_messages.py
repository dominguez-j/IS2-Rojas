from uuid import UUID

from app.application.model.message import SCOPE_CHANNEL
from app.application.port.outbound.message_repository import MessageRepository


class PurgeChannelMessagesService:
    """Elimina físicamente los mensajes de un canal eliminado."""

    def __init__(self, repository: MessageRepository) -> None:
        self._repository = repository

    async def execute(self, channel_id: UUID) -> int:
        return await self._repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id)
