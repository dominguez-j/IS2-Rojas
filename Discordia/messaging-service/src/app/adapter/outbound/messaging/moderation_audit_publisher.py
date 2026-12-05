"""Publica eventos de auditoría de moderación en RabbitMQ."""

from uuid import UUID, uuid4

from faststream.rabbit import RabbitBroker, RabbitExchange

from app.adapter.messaging.contract import ModerationMessageDeletedEvent
from app.adapter.messaging.topology import MODERATION_MESSAGE_DELETED_ROUTING_KEY
from app.application.model.message import Message
from app.core.logging import get_logger

log = get_logger()


class RabbitModerationAuditPublisher:
    """Publisher de los eventos de auditoría que consume Server Service.

    Un fallo del broker no rompe la operación: el borrado ya quedó persistido y el log de
    auditoría es best-effort, igual que el resto de los eventos entre instancias.
    """

    def __init__(self, broker: RabbitBroker, exchange: RabbitExchange) -> None:
        self._broker = broker
        self._exchange = exchange

    async def message_deleted(self, message: Message, *, server_id: UUID) -> None:
        try:
            event = ModerationMessageDeletedEvent.from_message(
                message,
                server_id=server_id,
                event_id=uuid4(),
            )
            confirmation = await self._broker.publish(
                event.model_dump(by_alias=True, mode="json"),
                exchange=self._exchange,
                routing_key=MODERATION_MESSAGE_DELETED_ROUTING_KEY,
                mandatory=False,
                persist=True,
                content_type="application/json",
                message_id=str(event.event_id),
            )
        except Exception:
            log.warning(
                "moderation_audit_publish_failed",
                message_id=str(message.id),
                server_id=str(server_id),
                exc_info=True,
            )
            return

        if confirmation is False:
            log.warning(
                "moderation_audit_not_confirmed",
                message_id=str(message.id),
                server_id=str(server_id),
            )
