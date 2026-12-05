"""Consume los eventos del exchange y los entrega a las conexiones locales.

Cada instancia declara su propia cola y recibe solo los eventos de los canales y usuarios que
tiene bindeados. La entrega es idempotente del lado del cliente (deduplica por id), así que una
redelivery no molesta.
"""

from collections.abc import Callable
from datetime import datetime
from typing import Annotated, Protocol
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import Field, TypeAdapter, ValidationError

from app.adapter.messaging.contract import (
    DmMessageCreatedEvent,
    DmMessageDeletedEvent,
    DmMessageUpdatedEvent,
    MentionCreatedEvent,
    MessageCreatedEvent,
    MessageDeletedEvent,
    MessageUpdatedEvent,
    ReactionUpdatedEvent,
)
from app.adapter.messaging.notification_contracts import AudienceNotice
from app.adapter.messaging.topology import audience_routing_key
from app.application.model.message import Message, ReactionUpdate
from app.application.model.notification import Audience, NotificationFrame
from app.core.logging import get_logger

log = get_logger()

AnyMessageEvent = Annotated[
    MessageCreatedEvent
    | MentionCreatedEvent
    | DmMessageCreatedEvent
    | DmMessageUpdatedEvent
    | DmMessageDeletedEvent
    | MessageUpdatedEvent
    | MessageDeletedEvent
    | ReactionUpdatedEvent
    | AudienceNotice,
    Field(discriminator="type"),
]
_EVENT_ADAPTER: TypeAdapter[AnyMessageEvent] = TypeAdapter(AnyMessageEvent)


class LocalDelivery(Protocol):
    """Entrega de los eventos a los sockets conectados a esta instancia."""

    async def deliver(self, message: Message) -> None: ...

    async def deliver_mention(
        self, message: Message, target_username: str, server_id: UUID
    ) -> None: ...

    async def deliver_notification(self, audience: Audience, frame: NotificationFrame) -> None: ...

    async def deliver_dm(self, message: Message, target_username: str) -> None: ...

    async def deliver_dm_updated(self, message: Message, target_username: str) -> None: ...

    async def deliver_dm_deleted(
        self,
        *,
        conversation_id: UUID,
        message_id: UUID,
        seq: int,
        deleted_at: datetime,
        target_username: str,
    ) -> None: ...

    async def deliver_updated(self, message: Message) -> None: ...

    async def deliver_deleted(
        self,
        *,
        channel_id: UUID,
        message_id: UUID,
        seq: int,
        change_seq: int | None,
        deleted_at: datetime,
    ) -> None: ...

    async def deliver_reaction(self, reaction: ReactionUpdate) -> None: ...


async def decode_raw(message: RabbitMessage) -> bytes:
    """El JSON se valida en el adaptador para poder descartar contratos inválidos."""
    return message.body


class MessageEventConsumer:
    """Registra el subscriber que reparte cada evento a las conexiones locales."""

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        queue: RabbitQueue,
        delivery_provider: Callable[[], LocalDelivery],
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._queue = queue
        self._delivery_provider = delivery_provider

    def register(self) -> None:
        @self._broker.subscriber(
            self._queue,
            self._exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_message_event(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = _EVENT_ADAPTER.validate_json(body)
        except ValidationError:
            log.warning(
                "message_event_discarded",
                message_id=message.message_id,
                reason="INVALID_CONTRACT",
            )
            await message.ack()
            return

        try:
            if isinstance(event, AudienceNotice):
                await self._deliver_notice(event, message.raw_message.routing_key)
            elif isinstance(event, MentionCreatedEvent):
                await self._delivery_provider().deliver_mention(
                    event.to_domain(),
                    event.target_username,
                    event.server_id,
                )
            elif isinstance(event, ReactionUpdatedEvent):
                await self._delivery_provider().deliver_reaction(event.to_domain())
            elif isinstance(event, MessageDeletedEvent):
                await self._delivery_provider().deliver_deleted(
                    channel_id=event.scope_id,
                    message_id=event.message_id,
                    seq=event.seq,
                    change_seq=event.change_seq,
                    deleted_at=event.deleted_at,
                )
            elif isinstance(event, DmMessageCreatedEvent):
                await self._delivery_provider().deliver_dm(
                    event.to_domain(),
                    event.target_username,
                )
            elif isinstance(event, DmMessageUpdatedEvent):
                await self._delivery_provider().deliver_dm_updated(
                    event.to_domain(),
                    event.target_username,
                )
            elif isinstance(event, DmMessageDeletedEvent):
                await self._delivery_provider().deliver_dm_deleted(
                    conversation_id=event.conversation_id,
                    message_id=event.message_id,
                    seq=event.seq,
                    deleted_at=event.deleted_at,
                    target_username=event.target_username,
                )
            elif isinstance(event, MessageUpdatedEvent):
                await self._delivery_provider().deliver_updated(event.to_domain())
            else:
                await self._delivery_provider().deliver(event.to_domain())
        except Exception:
            # La entrega en vivo es best-effort: el historial y la reconexión recuperan el hueco.
            log.warning(
                "message_event_delivery_failed",
                message_id=message.message_id,
                exc_info=True,
            )

        await message.ack()

    async def _deliver_notice(self, event: AudienceNotice, routing_key: str | None) -> None:
        audience = event.audience
        if routing_key != audience_routing_key(audience):
            log.warning(
                "audience_notice_discarded",
                event_id=str(event.event_id),
                reason="INVALID_AUDIENCE_ROUTE",
            )
            return

        await self._delivery_provider().deliver_notification(audience, event.frame)
