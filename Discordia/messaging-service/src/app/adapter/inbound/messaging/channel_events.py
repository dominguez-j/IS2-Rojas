"""Consume los eventos de ciclo de vida de canales emitidos por Server Service.

Server publica `channel.deleted` de forma transaccional (outbox) y esta cola es durable: el
evento sólo se descarta si el contrato es inválido. La purga es idempotente, así que una
redelivery no molesta.
"""

from collections.abc import Callable
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.messaging.contract import ChannelDeletedEvent
from app.application.port.inbound.channel_messaging import PurgeChannelMessages
from app.application.port.outbound.channel_access_cache import ChannelAccessCache
from app.core.logging import get_logger

log = get_logger()


class ChannelEventConsumer:
    """Registra el subscriber que purga los mensajes de los canales eliminados."""

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        queue: RabbitQueue,
        purge_provider: Callable[[], PurgeChannelMessages],
        invalidate_provider: Callable[[], ChannelAccessCache | None] | None = None,
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._queue = queue
        self._purge_provider = purge_provider
        self._invalidate_provider = invalidate_provider

    def register(self) -> None:
        @self._broker.subscriber(
            self._queue,
            self._exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_channel_event(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = ChannelDeletedEvent.model_validate_json(body)
        except ValidationError:
            log.warning(
                "channel_event_discarded",
                message_id=message.message_id,
                reason="INVALID_CONTRACT",
            )
            await message.ack()
            return

        await self._invalidate_cache(event.channel_id, message.message_id)

        try:
            purged = await self._purge_provider().execute(event.channel_id)
        except Exception:
            log.warning(
                "channel_message_purge_failed",
                message_id=message.message_id,
                channel_id=str(event.channel_id),
                exc_info=True,
            )
            await message.nack(requeue=True)
            return

        log.info(
            "channel_messages_purged",
            message_id=message.message_id,
            channel_id=str(event.channel_id),
            deleted_messages=purged,
        )
        await message.ack()

    async def _invalidate_cache(self, channel_id: UUID, message_id: str | None) -> None:
        """Invalida la autorización cacheada del canal antes de purgar sus mensajes.

        La caché es opcional: si falla, la purga sigue y el TTL acota cualquier entrada vieja.
        """
        if self._invalidate_provider is None:
            return
        cache = self._invalidate_provider()
        if cache is None:
            return
        try:
            await cache.invalidate_channel(channel_id)
        except Exception:
            log.warning(
                "channel_access_cache_invalidation_failed",
                message_id=message_id,
                channel_id=str(channel_id),
                exc_info=True,
            )
