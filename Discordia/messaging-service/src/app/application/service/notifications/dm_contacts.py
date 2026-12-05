"""Lleva a los contactos de DM los avisos sobre un usuario: su miniatura y su estado."""

from collections.abc import Callable, Sequence
from uuid import UUID

from app.application.model.notification import (
    PresenceRefreshFrame,
    ThumbnailRefreshFrame,
    UserAudience,
)
from app.application.port.outbound.audience_publisher import AudiencePublisher
from app.application.port.outbound.dm_contacts import DmContacts
from app.application.service.notifications.command import Notification, NotificationFollowup
from app.core.logging import get_logger

log = get_logger()

# Tope de contactos por aviso, para que alguien con muchísimos DMs no genere una ráfaga.
MAX_DM_CONTACTS = 200


class NotifyDmContacts:
    """Reenvía el aviso del dueño a la audiencia de usuario de cada contacto de DM.

    Los contactos se resuelven al recibir el aviso: el repositorio se arma junto con el resto de
    las dependencias, después del registro de avisos. Sin repositorio no hace nada.
    """

    def __init__(
        self,
        contacts: Callable[[], DmContacts | None],
        publisher: AudiencePublisher,
        *,
        limit: int = MAX_DM_CONTACTS,
    ) -> None:
        self._contacts = contacts
        self._publisher = publisher
        self._limit = limit

    async def execute(self, event_id: UUID, notices: Sequence[Notification]) -> None:
        contacts = self._contacts()
        if contacts is None:
            return
        for notice in dict.fromkeys(notices):
            if not isinstance(notice.audience, UserAudience) or not isinstance(
                notice.frame, ThumbnailRefreshFrame | PresenceRefreshFrame
            ):
                continue
            owner = notice.audience.username
            if notice.frame.username != owner:
                continue
            for contact in await contacts.contacts(owner, self._limit):
                if not await self._publisher.publish_to_user(contact, event_id, notice.frame):
                    log.warning("dm_contact_notice_failed", event_id=str(event_id))


class CombinedFollowup:
    """Corre varios seguimientos; la falla de uno no impide los demás."""

    def __init__(self, followups: Sequence[NotificationFollowup]) -> None:
        self._followups = tuple(followups)

    async def execute(self, event_id: UUID, notices: Sequence[Notification]) -> None:
        for followup in self._followups:
            try:
                await followup.execute(event_id, notices)
            except Exception:
                log.warning("notification_followup_failed", event_id=str(event_id))
