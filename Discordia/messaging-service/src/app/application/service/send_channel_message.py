from collections.abc import Callable
from datetime import UTC, datetime
from uuid import UUID, uuid4

from app.application.errors import (
    BlockedWordError,
    ChannelAccessDeniedError,
    ChannelNotTextualError,
    InvalidMessageContentError,
    MentionDirectoryUnavailableError,
    MessageTooLongError,
    NonceConflictError,
)
from app.application.model.blocked_words import contains_blocked_word
from app.application.model.channel_access import (
    SEND_MESSAGES_PERMISSION,
    VIEW_CHANNELS_PERMISSION,
)
from app.application.model.mentions import EMPTY_MENTION_PLAN, MentionPlan, parse_mentions
from app.application.model.message import SCOPE_CHANNEL, Message
from app.application.port.inbound.channel_messaging import SendChannelMessageCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.chat_push_publisher import ChatPushPublisher
from app.application.port.outbound.mention_directory import MentionDirectoryPort
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository
from app.core.logging import get_logger

log = get_logger()

TEXT_CHANNEL_TYPE = "TEXT"


class SendChannelMessageService:
    """Valida, autoriza, persiste y difunde un mensaje de canal.

    El `nonce` del cliente hace idempotente el envío: si ya existe un mensaje del mismo autor
    con ese nonce, se devuelve el existente sin crear otro ni volver a difundirlo.
    """

    def __init__(
        self,
        repository: MessageRepository,
        channel_access: ChannelAccessPort,
        mention_directory: MentionDirectoryPort,
        publisher: MessageEventPublisher,
        *,
        max_length: int,
        clock: Callable[[], datetime] | None = None,
        chat_push: ChatPushPublisher | None = None,
        attachment_channel_access: ChannelAccessPort | None = None,
    ) -> None:
        self._repository = repository
        self._channel_access = channel_access
        self._attachment_channel_access = attachment_channel_access or channel_access
        self._mention_directory = mention_directory
        self._publisher = publisher
        self._chat_push = chat_push
        self._max_length = max_length
        self._clock = clock or (lambda: datetime.now(UTC))

    async def execute(self, command: SendChannelMessageCommand) -> Message:
        content = command.content if command.content.strip() else ""
        if not content and command.attachment_upload_id is None:
            raise InvalidMessageContentError("El mensaje no puede estar vacío")
        if len(command.content) > self._max_length:
            raise MessageTooLongError(
                f"El mensaje supera el máximo de {self._max_length} caracteres"
            )

        access_port = (
            self._attachment_channel_access
            if command.attachment_upload_id is not None
            else self._channel_access
        )
        access = await access_port.authorize(command.channel_id, command.author_username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")
        if access.type != TEXT_CHANNEL_TYPE:
            raise ChannelNotTextualError("Solo los canales de texto aceptan mensajes")
        if not access.grants(SEND_MESSAGES_PERMISSION):
            raise ChannelAccessDeniedError(
                "El usuario no tiene permiso para enviar mensajes en este canal"
            )
        if contains_blocked_word(content, access.blocked_words):
            raise BlockedWordError("Tu mensaje contiene una palabra no permitida.")

        mention_plan = await self._resolve_mentions(
            command.channel_id, command.author_username, content
        )

        message = Message(
            id=uuid4(),
            scope_type=SCOPE_CHANNEL,
            scope_id=command.channel_id,
            author_username=command.author_username,
            content=content,
            created_at=self._clock(),
            nonce=command.nonce,
            mentions=mention_plan.tokens,
            mention_recipients=mention_plan.recipients,
            attachment_upload_id=command.attachment_upload_id,
        )
        saved, created = await self._repository.save_channel_message_if_absent(message)
        if not created:
            if saved.scope_type != message.scope_type or saved.scope_id != message.scope_id:
                raise NonceConflictError("El nonce ya fue usado en otro canal")
            if saved.attachment_upload_id != message.attachment_upload_id:
                raise NonceConflictError("El nonce ya fue usado con otro adjunto")
            return saved

        await self._publisher.message_created(saved)
        if saved.mention_recipients:
            await self._publisher.mentions_created(
                saved,
                saved.mention_recipients,
                server_id=access.server_id,
            )
        if self._chat_push is not None:
            await self._chat_push.channel_message_created(saved, server_id=access.server_id)
        return saved

    async def _resolve_mentions(
        self, channel_id: UUID, author_username: str, content: str
    ) -> MentionPlan:
        """Best-effort: si Server Service no responde, el mensaje se envía sin menciones."""
        if "@" not in content:
            return EMPTY_MENTION_PLAN
        try:
            directory = await self._mention_directory.mention_targets(channel_id, author_username)
        except MentionDirectoryUnavailableError:
            log.warning(
                "mention_directory_unavailable",
                channel_id=str(channel_id),
                author=author_username,
                exc_info=True,
            )
            return EMPTY_MENTION_PLAN
        return parse_mentions(content, directory, author_username=author_username)
