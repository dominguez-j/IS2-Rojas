"""Convierte una miniatura disponible en un aviso para su dueño."""

from uuid import UUID

from pydantic import BaseModel, Field

from app.application.model.notification import ThumbnailRefreshFrame, UserAudience, Username
from app.application.service.notifications.command import Notification


class ThumbnailUpdated(BaseModel):
    username: Username
    upload_id: UUID | None = Field(default=None, alias="uploadId")


class RefreshThumbnail:
    async def execute(self, event: ThumbnailUpdated) -> tuple[Notification, ...]:
        return (
            Notification(
                audience=UserAudience(username=event.username),
                frame=ThumbnailRefreshFrame(username=event.username, uploadId=event.upload_id),
            ),
        )
