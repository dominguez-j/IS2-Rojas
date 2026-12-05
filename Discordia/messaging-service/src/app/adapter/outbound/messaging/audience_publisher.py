from uuid import UUID

from faststream.rabbit import RabbitBroker, RabbitExchange

from app.adapter.messaging.notification_contracts import AudienceNotice
from app.adapter.messaging.topology import audience_routing_key
from app.application.model.notification import (
    Audience,
    ChannelAudience,
    ChannelDelivery,
    NotificationFrame,
    ServerAudience,
    UserAudience,
)
from app.core.logging import get_logger

log = get_logger()


class RabbitAudiencePublisher:
    def __init__(self, broker: RabbitBroker, exchange: RabbitExchange) -> None:
        self._broker = broker
        self._exchange = exchange

    async def publish_to_user(
        self, username: str, event_id: UUID, frame: NotificationFrame
    ) -> bool:
        return await self._publish(UserAudience(username=username), event_id, frame)

    async def publish_to_channel(
        self,
        channel_id: UUID,
        event_id: UUID,
        frame: NotificationFrame,
        *,
        delivery: ChannelDelivery = "all",
    ) -> bool:
        return await self._publish(
            ChannelAudience(channelId=channel_id, delivery=delivery), event_id, frame
        )

    async def publish_to_server(
        self, server_id: UUID, event_id: UUID, frame: NotificationFrame
    ) -> bool:
        return await self._publish(ServerAudience(serverId=server_id), event_id, frame)

    async def _publish(self, audience: Audience, event_id: UUID, frame: NotificationFrame) -> bool:
        try:
            notice = AudienceNotice(eventId=event_id, audience=audience, frame=frame)
            confirmation = await self._broker.publish(
                notice.model_dump(by_alias=True, mode="json"),
                exchange=self._exchange,
                routing_key=audience_routing_key(audience),
                mandatory=False,
                content_type="application/json",
                message_id=str(event_id),
            )
        except Exception:
            log.warning("audience_publish_failed", event_id=str(event_id), audience=audience.type)
            return False
        return confirmation is not False
