from collections.abc import Callable
from datetime import UTC, datetime
from uuid import uuid4

from app.application.errors import (
    CannotMessageSelfError,
    DmBlockedError,
    InvalidMessageContentError,
    InvalidRecipientError,
    MessageTooLongError,
    NonceConflictError,
    RecipientNotFoundError,
)
from app.application.model.dm_conversation import conversation_id_for
from app.application.model.message import SCOPE_DM, Message
from app.application.port.inbound.direct_messages import SendDirectMessageCommand
from app.application.port.outbound.chat_push_publisher import ChatPushPublisher
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.dm_policy import DmPolicyPort
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository

USERNAME_MIN_LENGTH = 3
USERNAME_MAX_LENGTH = 22


def normalized_username(value: str) -> str:
    normalized = value.strip().lower()
    if not (USERNAME_MIN_LENGTH <= len(normalized) <= USERNAME_MAX_LENGTH):
        raise InvalidRecipientError("El username del destinatario no es válido")
    return normalized


class SendDirectMessageService:
    """Valida, persiste y difunde un mensaje directo.

    La conversación se crea con el primer mensaje. El id determinístico y el índice único del
    par de usuarios hacen que dos primeros envíos concurrentes terminen en la misma conversación.
    El autor siempre sale del token; el cliente solo indica el destinatario.
    """

    def __init__(
        self,
        repository: MessageRepository,
        conversations: DmConversationRepository,
        dm_policy: DmPolicyPort,
        publisher: MessageEventPublisher,
        *,
        max_length: int,
        clock: Callable[[], datetime] | None = None,
        chat_push: ChatPushPublisher | None = None,
    ) -> None:
        self._repository = repository
        self._conversations = conversations
        self._dm_policy = dm_policy
        self._publisher = publisher
        self._chat_push = chat_push
        self._max_length = max_length
        self._clock = clock or (lambda: datetime.now(UTC))

    async def execute(self, command: SendDirectMessageCommand) -> Message:
        content = command.content if command.content.strip() else ""
        if not content and command.attachment_upload_id is None:
            raise InvalidMessageContentError("El mensaje no puede estar vacío")
        if len(command.content) > self._max_length:
            raise MessageTooLongError(
                f"El mensaje supera el máximo de {self._max_length} caracteres"
            )

        recipient = normalized_username(command.recipient_username)
        author = command.author_username.strip().lower()
        if recipient == author:
            raise CannotMessageSelfError("No podés enviarte un mensaje directo a vos mismo")

        expected_conversation_id = conversation_id_for(author, recipient)
        existing = await self._repository.find_by_author_and_nonce(author, command.nonce)
        if existing is not None:
            if existing.scope_type != SCOPE_DM or existing.scope_id != expected_conversation_id:
                raise NonceConflictError("El nonce ya fue usado en otra conversación")
            if existing.attachment_upload_id != command.attachment_upload_id:
                raise NonceConflictError("El nonce ya fue usado con otro adjunto")
            return existing

        policy = await self._dm_policy.check(author, recipient)
        if not policy.recipient_exists:
            raise RecipientNotFoundError("El destinatario no existe")
        if policy.blocked:
            raise DmBlockedError("No podés enviar mensajes a este usuario")

        now = self._clock()
        conversation = await self._conversations.get_or_create(
            author,
            recipient,
            created_at=now,
        )
        message = Message(
            id=uuid4(),
            scope_type=SCOPE_DM,
            scope_id=conversation.id,
            author_username=author,
            content=content,
            created_at=now,
            nonce=command.nonce,
            attachment_upload_id=command.attachment_upload_id,
        )
        saved, created = await self._repository.save_if_absent(message)
        if not created:
            if saved.scope_type != SCOPE_DM or saved.scope_id != expected_conversation_id:
                raise NonceConflictError("El nonce ya fue usado en otra conversación")
            if saved.attachment_upload_id != message.attachment_upload_id:
                raise NonceConflictError("El nonce ya fue usado con otro adjunto")
            return saved

        await self._publisher.dm_message_created(saved, (author, recipient))
        if self._chat_push is not None:
            await self._chat_push.direct_message_created(saved, recipient_username=recipient)
        return saved
