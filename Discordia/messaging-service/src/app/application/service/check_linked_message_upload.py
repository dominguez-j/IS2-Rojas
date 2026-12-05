from uuid import UUID

from app.application.errors import AttachmentUnavailableError, ChannelNotFoundError
from app.application.model.channel_access import VIEW_CHANNELS_PERMISSION
from app.application.model.message import SCOPE_CHANNEL
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.message_repository import MessageRepository
from app.application.port.outbound.message_upload import MessageUploadReservations, UploadStatus


class CheckLinkedMessageUploadService:
    def __init__(
        self,
        messages: MessageRepository,
        channels: ChannelAccessPort,
        conversations: DmConversationRepository,
        uploads: MessageUploadReservations,
    ) -> None:
        self._messages = messages
        self._channels = channels
        self._conversations = conversations
        self._uploads = uploads

    async def execute(self, username: str, message_id: UUID, upload_id: UUID) -> UploadStatus:
        message = await self._messages.find_by_id(message_id)
        if message is None or message.is_deleted or message.attachment_upload_id != upload_id:
            raise AttachmentUnavailableError("El adjunto no está disponible")
        if message.scope_type == SCOPE_CHANNEL:
            try:
                access = await self._channels.authorize(message.scope_id, username)
            except ChannelNotFoundError:
                raise AttachmentUnavailableError("El adjunto no está disponible") from None
            if not access.grants(VIEW_CHANNELS_PERMISSION):
                raise AttachmentUnavailableError("El adjunto no está disponible")
        else:
            conversation = await self._conversations.find_by_id(message.scope_id)
            if conversation is None or not conversation.includes(username):
                raise AttachmentUnavailableError("El adjunto no está disponible")
        return await self._uploads.status(message.author_username, upload_id)
