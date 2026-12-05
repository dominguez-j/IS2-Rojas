"""Contrato v1 de invalidación de la caché de autorización."""

from datetime import datetime
from typing import Annotated, Literal
from uuid import UUID

from pydantic import (
    BaseModel,
    ConfigDict,
    Field,
    StringConstraints,
    field_validator,
)

from app.application.model.notification import Username

Reason = Annotated[str, StringConstraints(min_length=1, max_length=80)]


class AuthorizationChangedEvent(BaseModel):
    """Cambio emitido por Server Service cuando una autorización cacheada puede quedar vieja."""

    model_config = ConfigDict(populate_by_name=True, extra="forbid")

    event_id: UUID = Field(alias="eventId")
    type: Literal["server.authorization.changed"] = "server.authorization.changed"
    version: Annotated[int, Field(strict=True, ge=1, le=1)]
    occurred_at: datetime = Field(alias="occurredAt")
    server_id: UUID = Field(alias="serverId")
    channel_ids: list[UUID] = Field(default_factory=list, alias="channelIds")
    usernames: list[Username] = Field(default_factory=list)
    reason: Reason

    @field_validator("channel_ids", "usernames")
    @classmethod
    def unique_values(cls, values: list[object]) -> list[object]:
        if len(values) != len(set(values)):
            raise ValueError("las listas de invalidación no pueden contener duplicados")
        return values
