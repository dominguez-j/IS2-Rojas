from collections.abc import Callable
from datetime import UTC, datetime

from app.application.errors import (
    MessageAccessDeniedError,
    MessageNotFoundError,
)
from app.application.model.message import SCOPE_DM, Message
from app.application.port.inbound.direct_messages import DeleteDirectMessageCommand
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository
from app.application.port.outbound.message_upload import AttachmentDeletionDispatch


class DeleteDirectMessageService:
    """Borra lógicamente un DM; solo su autor puede hacerlo.

    No hay moderación en conversaciones directas. El borrado es idempotente: si el mensaje ya
    estaba borrado se devuelve sin volver a difundirlo.
    """

    def __init__(
        self,
        repository: MessageRepository,
        conversations: DmConversationRepository,
        publisher: MessageEventPublisher,
        *,
        clock: Callable[[], datetime] | None = None,
        attachment_deletions: AttachmentDeletionDispatch | None = None,
    ) -> None:
        self._repository = repository
        self._conversations = conversations
        self._publisher = publisher
        self._clock = clock or (lambda: datetime.now(UTC))
        self._attachment_deletions = attachment_deletions

    async def execute(self, command: DeleteDirectMessageCommand) -> Message:
        message = await self._repository.find_by_id(command.message_id)
        if message is None or message.scope_type != SCOPE_DM:
            raise MessageNotFoundError("El mensaje no existe")

        if message.author_username != command.username.strip().lower():
            raise MessageAccessDeniedError("Solo el autor puede eliminar este mensaje")

        conversation = await self._conversations.find_by_id(message.scope_id)
        if conversation is None:
            raise MessageNotFoundError("El mensaje no existe")

        if message.is_deleted:
            return message

        deleted = await self._repository.mark_deleted(
            message.id,
            deleted_by=command.username.strip().lower(),
            deleted_at=self._clock(),
        )
        if deleted is None:
            raise MessageNotFoundError("El mensaje no existe")
        if deleted.attachment_upload_id is not None and self._attachment_deletions is not None:
            self._attachment_deletions.wake(deleted.id)

        await self._publisher.dm_message_deleted(
            deleted,
            (conversation.user_low, conversation.user_high),
        )
        return deleted
