"""Solicita una audiencia de servidores sin demorar el aviso al propio usuario."""

from collections.abc import Sequence
from uuid import UUID, uuid4

from app.application.model.notification import UserAudience
from app.application.model.server_membership import (
    ServerNotificationContext,
    UserServersMembershipQuery,
)
from app.application.port.outbound.server_membership_requests import (
    ServerMembershipRequestPublisher,
)
from app.application.service.notifications.command import Notification
from app.core.logging import get_logger

log = get_logger()


class RequestServerNotificationAudience:
    def __init__(self, publisher: ServerMembershipRequestPublisher) -> None:
        self._publisher = publisher

    async def execute(self, event_id: UUID, notices: Sequence[Notification]) -> None:
        for notice in dict.fromkeys(notices):
            if not isinstance(notice.audience, UserAudience):
                continue
            query = UserServersMembershipQuery(
                request_id=uuid4(),
                username=notice.audience.username,
                context=ServerNotificationContext(eventId=event_id, frame=notice.frame).model_dump(
                    by_alias=True, mode="json"
                ),
            )
            if not await self._publisher.request_memberships(query):
                log.warning("membership_request_failed", event_id=str(event_id))
