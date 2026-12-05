from collections.abc import Callable
from typing import Literal
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import AwareDatetime, BaseModel, Field, ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.application.port.outbound.message_upload import (
    AttachmentClosureRequest,
    UnlinkedAttachmentClosure,
)
from app.core.logging import get_logger

EXCHANGE = RabbitExchange(
    "bis.message-attachment-cleanup.v1", type=ExchangeType.DIRECT, durable=True
)
REQUEST_ROUTE = "attachment.cleanup.close.v1"
RESULT_ROUTE = "attachment.cleanup.closure-result.v1"
log = get_logger()


class CloseAttachmentCommand(BaseModel):
    upload_id: UUID
    actor_id: str = Field(pattern=r"^[a-z0-9._-]{3,22}$")
    scope_type: Literal["channel", "dm"]
    scope_id: UUID
    eligible_at: AwareDatetime


class AttachmentCleanupConsumer:
    def __init__(
        self, broker: RabbitBroker, closure_provider: Callable[[], UnlinkedAttachmentClosure]
    ) -> None:
        self._broker = broker
        self._closure_provider = closure_provider

    def register(self) -> None:
        queue = RabbitQueue(
            "messaging.message-attachment-cleanup.close.v1", durable=True, routing_key=REQUEST_ROUTE
        )

        @self._broker.subscriber(
            queue,
            EXCHANGE,
            decoder=decode_raw,
            ack_policy=AckPolicy.MANUAL,
            include_in_schema=False,
        )
        async def consume(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            command = CloseAttachmentCommand.model_validate_json(body)
        except ValidationError:
            log.warning("attachment_cleanup_request_invalid")
            await message.nack(requeue=False)
            return

        try:
            result = await self._closure_provider().close_unlinked_attachment(
                AttachmentClosureRequest(**command.model_dump())
            )
            confirmed = await self._broker.publish(
                {"upload_id": str(command.upload_id), "result": result},
                exchange=EXCHANGE,
                routing_key=RESULT_ROUTE,
                mandatory=True,
                persist=True,
                content_type="application/json",
                message_id=f"{command.upload_id}:{result}",
            )
            if not confirmed:
                raise RuntimeError("Attachment closure result unconfirmed")
        except Exception:
            log.warning("attachment_cleanup_reply_failed", upload_id=str(command.upload_id))
            # BIS conserva la tarea y reenvía el comando si el resultado no llega.
            await message.nack(requeue=False)
            return

        await message.ack()
