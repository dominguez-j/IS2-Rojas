"""Publica el aviso de cambio de estado de actividad por el mismo camino que los demás avisos."""

from uuid import uuid4

from app.application.model.notification import PresenceRefreshFrame, UserAudience
from app.application.port.outbound.audience_publisher import AudiencePublisher
from app.application.service.notifications.command import Notification, NotificationFollowup
from app.core.logging import get_logger

log = get_logger()


class RabbitPresencePublisher:
    """Avisa a los otros dispositivos del usuario y, con los seguimientos, a sus servidores (vía
    Server Service) y a sus contactos de DM."""

    def __init__(self, audiences: AudiencePublisher, followup: NotificationFollowup) -> None:
        self._audiences = audiences
        self._followup = followup

    async def publish(self, username: str) -> None:
        event_id = uuid4()
        frame = PresenceRefreshFrame(username=username)
        if not await self._audiences.publish_to_user(username, event_id, frame):
            log.warning("presence_publish_failed", event_id=str(event_id))
        await self._followup.execute(
            event_id, (Notification(audience=UserAudience(username=username), frame=frame),)
        )
