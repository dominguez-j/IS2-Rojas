"""Convierte un cambio de llamada privada en un aviso para sus dos participantes."""

from uuid import UUID

from pydantic import BaseModel, Field

from app.application.model.notification import CallRefreshFrame, UserAudience, Username
from app.application.service.notifications.command import Notification


class CallUpdated(BaseModel):
    call_id: UUID = Field(alias="callId")
    caller: Username
    callee: Username


class RefreshCall:
    async def execute(self, event: CallUpdated) -> tuple[Notification, ...]:
        frame = CallRefreshFrame(callId=event.call_id)
        return tuple(
            Notification(audience=UserAudience(username=username), frame=frame)
            for username in dict.fromkeys((event.caller, event.callee))
        )
