from collections.abc import Callable
from datetime import UTC, datetime

from app.application.errors import (
    InvalidMessageContentError,
    MessageAccessDeniedError,
    MessageNotFoundError,
    MessageTooLongError,
)
from app.application.model.message import SCOPE_DM, Message
from app.application.port.inbound.direct_messages import EditDirectMessageCommand
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository


class EditDirectMessageService:
    """Edita un DM; solo su autor puede hacerlo.

    No hay moderación en conversaciones directas. Guardar el mismo contenido no marca la edición
    ni vuelve a difundirla.
    """

    def __init__(
        self,
        repository: MessageRepository,
        conversations: DmConversationRepository,
        publisher: MessageEventPublisher,
        *,
        max_length: int,
        clock: Callable[[], datetime] | None = None,
    ) -> None:
        self._repository = repository
        self._conversations = conversations
        self._publisher = publisher
        self._max_length = max_length
        self._clock = clock or (lambda: datetime.now(UTC))

    async def execute(self, command: EditDirectMessageCommand) -> Message:
        content = command.content if command.content.strip() else ""
        if len(command.content) > self._max_length:
            raise MessageTooLongError(
                f"El mensaje supera el máximo de {self._max_length} caracteres"
            )

        message = await self._repository.find_by_id(command.message_id)
        if message is None or message.scope_type != SCOPE_DM or message.is_deleted:
            raise MessageNotFoundError("El mensaje no existe")

        if message.author_username != command.username.strip().lower():
            raise MessageAccessDeniedError("Solo el autor puede editar este mensaje")

        conversation = await self._conversations.find_by_id(message.scope_id)
        if conversation is None:
            raise MessageNotFoundError("El mensaje no existe")

        if not content and message.attachment_upload_id is None:
            raise InvalidMessageContentError("El mensaje no puede estar vacío")

        if message.content == content:
            return message

        edited = await self._repository.update_content(
            message.id,
            content=content,
            edited_at=self._clock(),
        )
        if edited is None:
            raise MessageNotFoundError("El mensaje no existe")

        await self._publisher.dm_message_updated(
            edited,
            (conversation.user_low, conversation.user_high),
        )
        return edited
