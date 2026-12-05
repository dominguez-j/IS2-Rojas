"""Contratos AMQP de entrada y de distribución de avisos."""

from typing import Literal, Self
from uuid import UUID

from pydantic import BaseModel, Field, model_validator

from app.application.model.notification import (
    Audience,
    CallRefreshFrame,
    ChannelAudience,
    ChannelRefreshFrame,
    NotificationFrame,
    PresenceRefreshFrame,
    ServerAudience,
    ThumbnailRefreshFrame,
    UserAudience,
    VoiceParticipantsRefreshFrame,
)


class SourceNotification[Payload](BaseModel):
    event_id: UUID = Field(alias="eventId")
    source: str
    type: str
    version: int = Field(strict=True, ge=1)
    payload: Payload


class AudienceNotice(BaseModel):
    type: Literal["audience.notification"] = "audience.notification"
    event_id: UUID = Field(alias="eventId")
    audience: Audience
    frame: NotificationFrame

    @model_validator(mode="after")
    def validate_thumbnail_recipient(self) -> Self:
        # Miniatura y estado de un usuario: a él, a sus contactos de DM (audiencia de usuario) o a
        # quienes observan sus servidores. Nunca a un canal.
        if isinstance(self.frame, ThumbnailRefreshFrame) and isinstance(
            self.audience, ChannelAudience
        ):
            raise ValueError("La miniatura se envía a usuarios o a observadores de un servidor")
        if isinstance(self.frame, ChannelRefreshFrame) and (
            not isinstance(self.audience, ChannelAudience)
            or self.audience.channel_id != self.frame.channel_id
        ):
            raise ValueError("El refresco se envía únicamente al canal indicado por el frame")
        if isinstance(self.frame, PresenceRefreshFrame) and isinstance(
            self.audience, ChannelAudience
        ):
            raise ValueError("El estado se envía a usuarios o a observadores de un servidor")
        if isinstance(self.frame, CallRefreshFrame) and not isinstance(self.audience, UserAudience):
            raise ValueError("El aviso de llamada se envía solo a sus participantes")
        if isinstance(self.frame, VoiceParticipantsRefreshFrame) and (
            not isinstance(self.audience, ServerAudience)
            or self.audience.server_id != self.frame.server_id
        ):
            raise ValueError("El aviso de participantes se envía al servidor del canal")
        return self
