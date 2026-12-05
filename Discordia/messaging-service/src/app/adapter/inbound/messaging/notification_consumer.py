"""Procesamiento común de un aviso de origen recibido desde AMQP."""

from uuid import UUID

from faststream.rabbit import RabbitMessage

from app.adapter.messaging.notification_registry import NotificationRegistry
from app.application.model.notification import ChannelAudience, ServerAudience, UserAudience
from app.application.port.outbound.audience_publisher import AudiencePublisher
from app.application.service.notifications.command import Notification
from app.core.logging import get_logger

log = get_logger()


class NotificationConsumer:
    def __init__(self, registry: NotificationRegistry, publisher: AudiencePublisher) -> None:
        self._registry = registry
        self._publisher = publisher

    async def process(self, queue: str, body: bytes, message: RabbitMessage) -> None:
        routing_key = message.raw_message.routing_key or ""
        entry = self._registry.resolve(queue, routing_key)
        if entry is None:
            log.warning("notification_discarded", queue=queue, reason="UNKNOWN_ROUTE")
            await message.ack()
            return

        try:
            event_id, notices = await entry.execute(body)
        except Exception:
            log.warning(
                "notification_discarded",
                queue=queue,
                routing_key=routing_key,
                reason="EVENT_FAILED",
            )
        else:
            for notice in dict.fromkeys(notices):
                try:
                    published = await self._publish(event_id, notice)
                except Exception:
                    published = False
                if not published:
                    log.warning(
                        "notification_publish_failed",
                        event_id=str(event_id),
                        audience=notice.audience.type,
                    )
            try:
                await entry.after_publish(event_id, notices)
            except Exception:
                log.warning("notification_followup_failed", event_id=str(event_id))

        await message.ack()

    async def _publish(self, event_id: UUID, notice: Notification) -> bool:
        match notice.audience:
            case UserAudience(username=username):
                return await self._publisher.publish_to_user(username, event_id, notice.frame)
            case ChannelAudience(channel_id=channel_id, delivery=delivery):
                return await self._publisher.publish_to_channel(
                    channel_id, event_id, notice.frame, delivery=delivery
                )
            case ServerAudience(server_id=server_id):
                return await self._publisher.publish_to_server(server_id, event_id, notice.frame)
