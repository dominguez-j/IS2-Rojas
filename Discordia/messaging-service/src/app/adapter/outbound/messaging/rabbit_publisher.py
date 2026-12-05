"""Publica eventos de mensajes en el exchange direct de RabbitMQ."""

from collections.abc import Callable, Collection
from datetime import UTC, datetime
from uuid import UUID, uuid4

from faststream.rabbit import RabbitBroker, RabbitExchange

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
from app.adapter.messaging.topology import (
    dm_user_routing_key,
    mention_user_routing_key,
    message_routing_key,
)
from app.application.model.message import Message, ReactionUpdate
from app.core.logging import get_logger

log = get_logger()

MessageEvent = (
    MessageCreatedEvent
    | MentionCreatedEvent
    | DmMessageCreatedEvent
    | DmMessageUpdatedEvent
    | DmMessageDeletedEvent
    | MessageUpdatedEvent
    | MessageDeletedEvent
    | ReactionUpdatedEvent
)


class RabbitMessageEventPublisher:
    """Publisher de eventos entre instancias.

    Un fallo del broker no rompe la operación: el cambio ya quedó persistido y el resto de los
    usuarios lo recupera por `afterSeq` o por el historial.
    """

    def __init__(
        self,
        broker: RabbitBroker,
        exchange: RabbitExchange,
        *,
        clock: Callable[[], datetime] | None = None,
    ) -> None:
        self._broker = broker
        self._exchange = exchange
        self._clock = clock or (lambda: datetime.now(UTC))

    async def message_created(self, message: Message) -> None:
        event = MessageCreatedEvent.from_message(
            message,
            event_id=uuid4(),
            occurred_at=self._clock(),
        )
        await self._publish(
            event,
            routing_key=message_routing_key(message.scope_id),
            message_id=message.id,
        )

    async def mentions_created(
        self,
        message: Message,
        recipients: Collection[str],
        *,
        server_id: UUID,
    ) -> None:
        occurred_at = self._clock()
        for target_username in recipients:
            event = MentionCreatedEvent.from_message(
                message,
                target_username=target_username,
                server_id=server_id,
                event_id=uuid4(),
                occurred_at=occurred_at,
            )
            await self._publish(
                event,
                routing_key=mention_user_routing_key(target_username),
                message_id=message.id,
            )

    async def dm_message_created(self, message: Message, participants: tuple[str, str]) -> None:
        occurred_at = self._clock()
        for target_username in participants:
            event = DmMessageCreatedEvent.from_message(
                message,
                participants,
                target_username=target_username,
                event_id=uuid4(),
                occurred_at=occurred_at,
            )
            await self._publish(
                event,
                routing_key=dm_user_routing_key(target_username),
                message_id=message.id,
            )

    async def dm_message_updated(self, message: Message, participants: tuple[str, str]) -> None:
        occurred_at = self._clock()
        for target_username in participants:
            event = DmMessageUpdatedEvent.from_message(
                message,
                participants,
                target_username=target_username,
                event_id=uuid4(),
                occurred_at=occurred_at,
            )
            await self._publish(
                event,
                routing_key=dm_user_routing_key(target_username),
                message_id=message.id,
            )

    async def dm_message_deleted(self, message: Message, participants: tuple[str, str]) -> None:
        occurred_at = self._clock()
        for target_username in participants:
            event = DmMessageDeletedEvent.from_message(
                message,
                participants,
                target_username=target_username,
                event_id=uuid4(),
                occurred_at=occurred_at,
            )
            await self._publish(
                event,
                routing_key=dm_user_routing_key(target_username),
                message_id=message.id,
            )

    async def message_updated(self, message: Message) -> None:
        event = MessageUpdatedEvent.from_message(
            message,
            event_id=uuid4(),
            occurred_at=self._clock(),
        )
        await self._publish(
            event,
            routing_key=message_routing_key(message.scope_id),
            message_id=message.id,
        )

    async def message_deleted(self, message: Message) -> None:
        event = MessageDeletedEvent.from_message(
            message,
            event_id=uuid4(),
            occurred_at=self._clock(),
        )
        await self._publish(
            event,
            routing_key=message_routing_key(message.scope_id),
            message_id=message.id,
        )

    async def reaction_updated(self, reaction: ReactionUpdate) -> None:
        event = ReactionUpdatedEvent.from_domain(
            reaction,
            event_id=uuid4(),
            occurred_at=self._clock(),
        )
        await self._publish(
            event,
            routing_key=message_routing_key(reaction.channel_id),
            message_id=reaction.message_id,
        )

    async def _publish(
        self,
        event: MessageEvent,
        *,
        routing_key: str,
        message_id: UUID,
    ) -> None:
        try:
            confirmation = await self._broker.publish(
                event.model_dump(by_alias=True, mode="json"),
                exchange=self._exchange,
                routing_key=routing_key,
                mandatory=False,
                persist=True,
                content_type="application/json",
                message_id=str(event.event_id),
            )
        except Exception:
            log.warning(
                "message_event_publish_failed",
                message_id=str(message_id),
                event_type=event.type,
                routing_key=routing_key,
                exc_info=True,
            )
            return

        if confirmation is False:
            log.warning(
                "message_event_not_confirmed",
                message_id=str(message_id),
                event_type=event.type,
                routing_key=routing_key,
            )
