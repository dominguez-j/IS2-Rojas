from asyncio import timeout
from uuid import UUID, uuid4

from faststream.rabbit import RabbitBroker, RabbitExchange

from app.adapter.messaging.chat_push_contract import (
    CONTENT_SLICE_LIMIT,
    ChannelMessagePushCreated,
    DirectMessagePushCreated,
)
from app.adapter.messaging.topology import channel_push_routing_key, dm_push_routing_key
from app.application.model.message import Message
from app.core.logging import get_logger

log = get_logger()


def _content_preview(message: Message) -> str:
    if not message.content and message.attachment_upload_id is not None:
        return "Archivo adjunto"
    return message.content[:CONTENT_SLICE_LIMIT]


class RabbitChatPushPublisher:
    """Publica una señal best effort para NS una vez guardado el mensaje."""

    def __init__(self, broker: RabbitBroker, exchange: RabbitExchange) -> None:
        self._broker = broker
        self._exchange = exchange

    async def direct_message_created(self, message: Message, *, recipient_username: str) -> None:
        try:
            event = DirectMessagePushCreated(
                event_id=uuid4(),
                message_id=message.id,
                occurred_at=message.created_at,
                author_username=message.author_username,
                content_slice=_content_preview(message),
                conversation_id=message.scope_id,
                recipient_username=recipient_username,
            )
            await self._publish(event, dm_push_routing_key(event.recipient_username))
        except Exception as error:
            self._log_failure(message, error)

    async def channel_message_created(self, message: Message, *, server_id: UUID) -> None:
        try:
            event = ChannelMessagePushCreated(
                event_id=uuid4(),
                message_id=message.id,
                occurred_at=message.created_at,
                author_username=message.author_username,
                content_slice=_content_preview(message),
                server_id=server_id,
                channel_id=message.scope_id,
            )
            await self._publish(event, channel_push_routing_key(server_id, message.scope_id))
        except Exception as error:
            self._log_failure(message, error)

    async def _publish(
        self, event: DirectMessagePushCreated | ChannelMessagePushCreated, routing_key: str
    ) -> None:
        async with timeout(1):
            confirmation = await self._broker.publish(
                event.model_dump(by_alias=True, mode="json"),
                exchange=self._exchange,
                routing_key=routing_key,
                mandatory=False,
                persist=False,
                content_type="application/json",
                message_id=str(event.event_id),
            )
        if confirmation is False:
            log.warning(
                "chat_push.publish_not_confirmed",
                message_id=str(event.message_id),
                scope=event.scope,
            )

    @staticmethod
    def _log_failure(message: Message, error: Exception) -> None:
        log.warning(
            "chat_push.publish_failed",
            message_id=str(message.id),
            scope=message.scope_type,
            error_type=type(error).__name__,
        )
