"""Convierte un cambio de estado elegido en User Service en un aviso, si cambia lo visible."""

from collections.abc import Callable

from pydantic import BaseModel

from app.application.model.notification import PresenceRefreshFrame, UserAudience, Username
from app.application.model.presence import ChosenState
from app.application.service.notifications.command import Notification
from app.application.service.presence import PresenceService


class PresenceStateChanged(BaseModel):
    username: Username
    state: ChosenState


class RefreshPresence:
    """El servicio se resuelve al recibir el evento: el registro se arma antes que Redis."""

    def __init__(self, presence: Callable[[], PresenceService | None]) -> None:
        self._presence = presence

    async def execute(self, event: PresenceStateChanged) -> tuple[Notification, ...]:
        presence = self._presence()
        if presence is None:
            return ()
        if await presence.state_changed(event.username, event.state) is None:
            return ()
        return (
            Notification(
                audience=UserAudience(username=event.username),
                frame=PresenceRefreshFrame(username=event.username),
            ),
        )
