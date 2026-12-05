"""Contrato de los comandos de transformación de notificaciones."""

from collections.abc import Sequence
from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.application.model.notification import Audience, NotificationFrame


@dataclass(frozen=True, slots=True)
class Notification:
    audience: Audience
    frame: NotificationFrame


class NotificationCommand[Event](Protocol):
    async def execute(self, event: Event) -> Sequence[Notification]: ...


class NotificationFollowup(Protocol):
    """Trabajo independiente que se intenta después de publicar la audiencia inmediata."""

    async def execute(self, event_id: UUID, notices: Sequence[Notification]) -> None: ...
