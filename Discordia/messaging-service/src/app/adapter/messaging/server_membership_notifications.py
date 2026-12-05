"""Traduce respuestas de membresías en avisos de audiencia, sin estado de correlación local."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from typing import TYPE_CHECKING
from uuid import UUID

from app.adapter.messaging.server_membership_contracts import (
    MembershipFailed,
    UserServersMembershipResponse,
)
from app.application.model.notification import (
    PresenceRefreshFrame,
    ServerAudience,
    ThumbnailRefreshFrame,
)
from app.application.model.server_membership import ServerNotificationContext
from app.application.service.notifications.command import Notification
from app.core.logging import get_logger

log = get_logger()

if TYPE_CHECKING:
    from app.adapter.messaging.notification_registry import NotificationRoute


@dataclass(frozen=True, slots=True)
class MembershipNotificationRegistration:
    route: NotificationRoute

    async def execute(self, body: bytes) -> tuple[UUID, Sequence[Notification]]:
        response = UserServersMembershipResponse.model_validate_json(body)
        payload = response.payload
        if isinstance(payload, MembershipFailed):
            log.warning("membership_resolution_failed", request_id=str(response.correlation_id))
            return response.event_id, ()
        context = ServerNotificationContext.model_validate(payload.context)
        if (
            not isinstance(context.frame, ThumbnailRefreshFrame | PresenceRefreshFrame)
            or context.frame.username != payload.username
        ):
            raise ValueError("El usuario del aviso no coincide con la consulta resuelta")
        return context.event_id, tuple(
            Notification(audience=ServerAudience(serverId=server_id), frame=context.frame)
            for server_id in payload.server_ids
        )

    async def after_publish(self, event_id: UUID, notices: Sequence[Notification]) -> None:
        pass
