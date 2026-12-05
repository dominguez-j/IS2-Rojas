from collections.abc import Callable
from datetime import UTC, datetime
from uuid import UUID

from app.application.errors import (
    BlockedWordError,
    ChannelAccessDeniedError,
    InvalidMessageContentError,
    MentionDirectoryUnavailableError,
    MessageNotFoundError,
    MessageTooLongError,
)
from app.application.model.blocked_words import contains_blocked_word
from app.application.model.channel_access import (
    SEND_MESSAGES_PERMISSION,
    VIEW_CHANNELS_PERMISSION,
)
from app.application.model.mentions import EMPTY_MENTION_PLAN, MentionPlan, parse_mentions
from app.application.model.message import Message
from app.application.port.inbound.channel_messaging import EditChannelMessageCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.mention_directory import MentionDirectoryPort
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository
from app.core.logging import get_logger

log = get_logger()


class EditChannelMessageService:
    """Reemplaza el contenido de un mensaje; solo su autor puede hacerlo.

    A diferencia del borrado, `manage_messages` no habilita editar mensajes ajenos. Guardar el
    mismo contenido no marca la edición ni vuelve a difundirla, así un reintento es inocuo.

    Editar publica contenido nuevo, así que exige lo mismo que enviar: `send_messages` (que el
    silencio revoca) y que el texto no tenga palabras prohibidas. Si no, un usuario silenciado
    podía seguir publicando al editar un mensaje viejo, o esquivar el filtro editando.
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
    ) -> None:
        self._repository = repository
        self._channel_access = channel_access
        self._mention_directory = mention_directory
        self._publisher = publisher
        self._max_length = max_length
        self._clock = clock or (lambda: datetime.now(UTC))

    async def execute(self, command: EditChannelMessageCommand) -> Message:
        content = command.content if command.content.strip() else ""
        if len(command.content) > self._max_length:
            raise MessageTooLongError(
                f"El mensaje supera el máximo de {self._max_length} caracteres"
            )

        message = await self._repository.find_by_id(command.message_id)
        if message is None or message.is_deleted:
            raise MessageNotFoundError("El mensaje no existe")

        access = await self._channel_access.authorize(message.scope_id, command.username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")

        if message.author_username != command.username:
            raise ChannelAccessDeniedError("Solo el autor puede editar este mensaje")

        if not content and message.attachment_upload_id is None:
            raise InvalidMessageContentError("El mensaje no puede estar vacío")

        if message.content == content:
            return message

        if not access.grants(SEND_MESSAGES_PERMISSION):
            raise ChannelAccessDeniedError(
                "El usuario no tiene permiso para enviar mensajes en este canal"
            )
        if contains_blocked_word(content, access.blocked_words):
            raise BlockedWordError("Tu mensaje contiene una palabra no permitida.")

        mention_plan = await self._resolve_mentions(message.scope_id, command.username, content)

        edited = await self._repository.update_content(
            message.id,
            content=content,
            edited_at=self._clock(),
            mentions=mention_plan.tokens,
            mention_recipients=mention_plan.recipients,
        )
        if edited is None:
            raise MessageNotFoundError("El mensaje no existe")

        # Las ediciones actualizan la metadata pero no vuelven a notificar menciones.
        await self._publisher.message_updated(edited)
        return edited

    async def _resolve_mentions(
        self, channel_id: UUID, author_username: str, content: str
    ) -> MentionPlan:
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
