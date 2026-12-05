"""Avisos descartables y destinos de distribución."""

from typing import Annotated, Literal
from uuid import UUID

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    SerializerFunctionWrapHandler,
    StringConstraints,
    model_serializer,
)

Username = Annotated[str, StringConstraints(pattern=r"^[a-z0-9._-]{3,22}$")]
ChannelDelivery = Literal["subscribers", "observers", "all"]


class _NotificationModel(BaseModel):
    model_config = ConfigDict(frozen=True, extra="forbid")


class UserAudience(_NotificationModel):
    type: Literal["user"] = "user"
    username: Username


class ChannelAudience(_NotificationModel):
    type: Literal["channel"] = "channel"
    channel_id: UUID = Field(alias="channelId")
    delivery: ChannelDelivery = "all"


class ServerAudience(_NotificationModel):
    type: Literal["server"] = "server"
    server_id: UUID = Field(alias="serverId")


Audience = Annotated[
    UserAudience | ChannelAudience | ServerAudience,
    Field(discriminator="type"),
]


class ThumbnailRefreshFrame(_NotificationModel):
    type: Literal["thumbnail-refresh"] = "thumbnail-refresh"
    username: Username
    upload_id: UUID | None = Field(default=None, alias="uploadId")

    @model_serializer(mode="wrap")
    def serialize(self, handler: SerializerFunctionWrapHandler) -> dict:
        payload = handler(self)
        if self.upload_id is None:
            # Conservar el frame anterior durante el despliegue de productores viejos.
            payload.pop("uploadId", None)
            payload.pop("upload_id", None)
        return payload


class ChannelRefreshFrame(_NotificationModel):
    type: Literal["channel-refresh"] = "channel-refresh"
    channel_id: UUID = Field(alias="channelId")


class CallRefreshFrame(_NotificationModel):
    """Una llamada privada cambió de estado: el cliente la vuelve a consultar a voice-service."""

    type: Literal["call-refresh"] = "call-refresh"
    call_id: UUID = Field(alias="callId")


class VoiceParticipantsRefreshFrame(_NotificationModel):
    """Cambió quién está en un canal de voz: el cliente vuelve a pedir los participantes."""

    type: Literal["voice-participants-refresh"] = "voice-participants-refresh"
    server_id: UUID = Field(alias="serverId")
    channel_id: UUID = Field(alias="channelId")


class PresenceRefreshFrame(_NotificationModel):
    """Cambió el estado de actividad visible de un usuario: el cliente lo vuelve a consultar."""

    type: Literal["presence-refresh"] = "presence-refresh"
    username: Username


NotificationFrame = Annotated[
    ThumbnailRefreshFrame
    | ChannelRefreshFrame
    | CallRefreshFrame
    | VoiceParticipantsRefreshFrame
    | PresenceRefreshFrame,
    Field(discriminator="type"),
]
