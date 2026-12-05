from datetime import UTC, timedelta
from unicodedata import category
from uuid import UUID

from app.application.errors import (
    CannotMessageSelfError,
    ChannelAccessDeniedError,
    ChannelNotTextualError,
    DmBlockedError,
    InvalidMessageContentError,
    RecipientNotFoundError,
)
from app.application.model.channel_access import SEND_MESSAGES_PERMISSION, VIEW_CHANNELS_PERMISSION
from app.application.model.dm_conversation import conversation_id_for
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.dm_policy import DmPolicyPort
from app.application.port.outbound.message_upload import (
    MessageUploadReservations,
    PreparedMessageAttachments,
    UploadDestination,
    UploadGrant,
    UploadStatus,
)
from app.application.service.send_direct_message import normalized_username

ATTACHMENT_LINK_GRACE_PERIOD = timedelta(hours=24)


class PrepareMessageUploadService:
    def __init__(
        self,
        channel_access: ChannelAccessPort,
        dm_policy: DmPolicyPort,
        reservations: MessageUploadReservations,
        attachments: PreparedMessageAttachments,
    ) -> None:
        self._channel_access = channel_access
        self._dm_policy = dm_policy
        self._reservations = reservations
        self._attachments = attachments

    async def status(self, actor: str, upload_id: UUID) -> UploadStatus:
        return await self._reservations.status(actor, upload_id)

    async def for_channel(
        self, actor: str, key: UUID, channel_id: UUID, filename: str
    ) -> UploadGrant:
        access = await self._channel_access.authorize(channel_id, actor)
        if not access.grants(VIEW_CHANNELS_PERMISSION) or not access.grants(
            SEND_MESSAGES_PERMISSION
        ):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para enviar en el canal")
        if access.type != "TEXT":
            raise ChannelNotTextualError("Solo los canales de texto aceptan adjuntos")
        return await self._reserve(
            actor, key, UploadDestination(channel_id, access.server_id), filename, SCOPE_CHANNEL
        )

    async def for_dm(
        self, actor: str, key: UUID, recipient_username: str, filename: str
    ) -> UploadGrant:
        recipient = normalized_username(recipient_username)
        if recipient == actor:
            raise CannotMessageSelfError("No podés enviarte un adjunto a vos mismo")
        policy = await self._dm_policy.check(actor, recipient)
        if not policy.recipient_exists:
            raise RecipientNotFoundError("El destinatario no existe")
        if policy.blocked:
            raise DmBlockedError("No podés enviar mensajes a este usuario")
        return await self._reserve(
            actor, key, UploadDestination(conversation_id_for(actor, recipient)), filename, SCOPE_DM
        )

    async def _reserve(
        self, actor: str, key: UUID, destination: UploadDestination, filename: str, scope_type: str
    ) -> UploadGrant:
        if "/" in filename or "\\" in filename or any(category(char) == "Cc" for char in filename):
            raise InvalidMessageContentError("Indicá un nombre de archivo sin rutas ni controles")
        filename = filename.strip()
        if not filename or filename in (".", "..") or len(filename) > 255:
            raise InvalidMessageContentError(
                "Indicá un nombre de archivo válido de hasta 255 caracteres"
            )
        grant = await self._reservations.reserve(actor, key, destination, filename)
        await self._attachments.record_prepared_attachment(
            grant.upload_id,
            actor,
            scope_type,
            destination.scope_id,
            link_before=grant.expires_at.astimezone(UTC) + ATTACHMENT_LINK_GRACE_PERIOD,
            filename=filename,
        )
        return grant
