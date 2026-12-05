from typing import Protocol
from uuid import UUID

from app.application.model.notification import ChannelDelivery, NotificationFrame


class AudiencePublisher(Protocol):
    """Intenta publicar un aviso. El resultado no confirma entrega al socket."""

    async def publish_to_user(
        self, username: str, event_id: UUID, frame: NotificationFrame
    ) -> bool: ...

    async def publish_to_channel(
        self,
        channel_id: UUID,
        event_id: UUID,
        frame: NotificationFrame,
        *,
        delivery: ChannelDelivery = "all",
    ) -> bool: ...

    async def publish_to_server(
        self, server_id: UUID, event_id: UUID, frame: NotificationFrame
    ) -> bool: ...
