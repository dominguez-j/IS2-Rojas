"""Datos de aplicación para resolver la audiencia de servidores de un usuario."""

from dataclasses import dataclass
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, JsonValue

from app.application.model.notification import NotificationFrame


@dataclass(frozen=True, slots=True)
class UserServersMembershipQuery:
    request_id: UUID
    username: str
    context: dict[str, JsonValue] | None = None


class ServerNotificationContext(BaseModel):
    """Contexto que SS devuelve opaco y MS valida antes de difundir."""

    model_config = ConfigDict(extra="forbid")

    event_id: UUID = Field(alias="eventId")
    frame: NotificationFrame
