"""Convierte un cambio de participantes de un canal de voz en un aviso para su servidor."""

from uuid import UUID

from pydantic import BaseModel, Field

from app.application.model.notification import ServerAudience, VoiceParticipantsRefreshFrame
from app.application.service.notifications.command import Notification


class ParticipantsChanged(BaseModel):
    server_id: UUID = Field(alias="serverId")
    channel_id: UUID = Field(alias="channelId")


class RefreshVoiceParticipants:
    async def execute(self, event: ParticipantsChanged) -> tuple[Notification, ...]:
        # Llega a quienes miran el servidor: son los que ven la barra de canales de voz.
        return (
            Notification(
                audience=ServerAudience(serverId=event.server_id),
                frame=VoiceParticipantsRefreshFrame(
                    serverId=event.server_id, channelId=event.channel_id
                ),
            ),
        )
