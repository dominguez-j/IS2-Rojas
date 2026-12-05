from base64 import urlsafe_b64encode
from collections.abc import Callable
from typing import Annotated, Literal
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitMessage, RabbitQueue
from pydantic import AwareDatetime, BaseModel, ConfigDict, StringConstraints, ValidationError

from app.adapter.inbound.messaging.raw_message import decode_raw
from app.application.model.chat_push import DirectMessagePush
from app.application.service.chat_push import SendChatPush
from app.core.logging import get_logger

log = get_logger(__name__)

Username = Annotated[str, StringConstraints(pattern=r"^[a-z0-9._-]{3,22}$")]


def dm_push_key(username: str) -> str:
    segment = urlsafe_b64encode(username.encode("utf-8")).decode("ascii").rstrip("=")
    return f"message.notification.dm.{segment}.v1"


class DirectMessageEvent(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    eventId: UUID
    messageId: UUID
    occurredAt: AwareDatetime
    authorUsername: Username
    recipientUsername: Username
    conversationId: UUID
    scope: Literal["dm"]
    contentSlice: Annotated[str, StringConstraints(max_length=40)]


class ChatPushConsumer:
    def __init__(self, service_provider: Callable[[], SendChatPush | None]) -> None:
        self._service_provider = service_provider

    def register(self, broker: RabbitBroker, queue: RabbitQueue) -> None:
        # Subscribe via the default exchange so FastStream does not add a static binding.
        @broker.subscriber(queue, ack_policy=AckPolicy.MANUAL, decoder=decode_raw)
        async def consume(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message.raw_message.routing_key, message)

    async def process(self, body: bytes, routing_key: str | None, message: RabbitMessage) -> None:
        try:
            event = DirectMessageEvent.model_validate_json(body)
        except ValidationError:
            log.warning("push.chat.discarded", reason="INVALID_CONTRACT")
            await message.ack()
            return

        if (
            routing_key != dm_push_key(event.recipientUsername)
            or event.authorUsername == event.recipientUsername
        ):
            log.warning(
                "push.chat.discarded", reason="INVALID_AUDIENCE", event_id=str(event.eventId)
            )
        else:
            try:
                service = self._service_provider()
                if service is None:
                    raise RuntimeError("Chat push is unavailable")
                await service.execute(
                    DirectMessagePush(
                        event.messageId,
                        event.conversationId,
                        event.authorUsername,
                        event.recipientUsername,
                        event.contentSlice,
                    )
                )
            except Exception as error:
                log.warning(
                    "push.chat.discarded",
                    reason="PROCESSING_FAILED",
                    event_id=str(event.eventId),
                    error_type=type(error).__name__,
                )
        await message.ack()
