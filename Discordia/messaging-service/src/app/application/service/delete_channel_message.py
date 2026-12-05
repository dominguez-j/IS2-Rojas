from collections.abc import Callable
from datetime import UTC, datetime

from app.application.errors import (
    ChannelAccessDeniedError,
    MessageNotFoundError,
)
from app.application.model.channel_access import (
    MANAGE_MESSAGES_PERMISSION,
    VIEW_CHANNELS_PERMISSION,
)
from app.application.model.message import Message
from app.application.port.inbound.channel_messaging import DeleteChannelMessageCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository
from app.application.port.outbound.message_upload import AttachmentDeletionDispatch
from app.application.port.outbound.moderation_audit_publisher import ModerationAuditPublisher


class DeleteChannelMessageService:
    """Elimina un mensaje: el autor siempre, o quien tenga `manage_messages`.

    El borrado es lógico e idempotente: si ya estaba borrado se devuelve sin volver a
    difundirlo. La moderación se resuelve contra Server Service, igual que el envío.
    """

    def __init__(
        self,
        repository: MessageRepository,
        channel_access: ChannelAccessPort,
        publisher: MessageEventPublisher,
        audit: ModerationAuditPublisher | None = None,
        *,
        clock: Callable[[], datetime] | None = None,
        attachment_deletions: AttachmentDeletionDispatch | None = None,
    ) -> None:
        self._repository = repository
        self._channel_access = channel_access
        self._publisher = publisher
        self._audit = audit
        self._clock = clock or (lambda: datetime.now(UTC))
        self._attachment_deletions = attachment_deletions

    async def execute(self, command: DeleteChannelMessageCommand) -> Message:
        message = await self._repository.find_by_id(command.message_id)
        if message is None:
            raise MessageNotFoundError("El mensaje no existe")

        access = await self._channel_access.authorize(message.scope_id, command.username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")

        if message.is_deleted:
            return message

        if message.author_username != command.username and not access.grants(
            MANAGE_MESSAGES_PERMISSION
        ):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para eliminar este mensaje")

        deleted = await self._repository.mark_deleted(
            message.id,
            deleted_by=command.username,
            deleted_at=self._clock(),
        )
        if deleted is None:
            raise MessageNotFoundError("El mensaje no existe")
        if deleted.attachment_upload_id is not None and self._attachment_deletions is not None:
            self._attachment_deletions.wake(deleted.id)

        await self._publisher.message_deleted(deleted)
        # Solo es una acción de moderación si borra otro: el autor borrando lo suyo no se audita.
        if self._audit is not None and deleted.deleted_by != message.author_username:
            await self._audit.message_deleted(deleted, server_id=access.server_id)
        return deleted
