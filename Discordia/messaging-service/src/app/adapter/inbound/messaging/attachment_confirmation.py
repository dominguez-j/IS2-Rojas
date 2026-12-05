from collections.abc import Callable

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitMessage
from pydantic import ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.messaging.attachment_confirmation_contract import AttachmentUploadConfirmed
from app.adapter.messaging.topology import attachment_confirmation_queue, attachment_upload_exchange
from app.application.service.confirm_message_attachment import ConfirmMessageAttachmentService
from app.core.logging import get_logger

log = get_logger()


class AttachmentConfirmationConsumer:
    def __init__(
        self, broker: RabbitBroker, service: Callable[[], ConfirmMessageAttachmentService]
    ) -> None:
        self._broker = broker
        self._service = service

    def register(self) -> None:
        @self._broker.subscriber(
            attachment_confirmation_queue(),
            attachment_upload_exchange(),
            decoder=decode_raw,
            ack_policy=AckPolicy.MANUAL,
            include_in_schema=False,
        )
        async def consume(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = AttachmentUploadConfirmed.model_validate_json(body)
            if message.raw_message.message_id != str(event.event_id):
                raise ValueError("Invalid AMQP message_id")
        except (ValidationError, ValueError):
            log.warning("attachment_confirmation_invalid")
            await message.nack(requeue=False)
            return

        try:
            resolved = await self._service().execute(
                event.upload_id, event.generation, event.confirmed_at
            )
        except Exception as failure:
            log.warning(
                "attachment_confirmation_persistence_failed",
                event_id=str(event.event_id),
                error_type=type(failure).__name__,
            )
        else:
            if resolved:
                await message.ack()
                return
            log.warning("attachment_confirmation_preparation_missing", event_id=str(event.event_id))

        # Bound hot redelivery. The replay of visible pending attachments is handled in F4.
        await message.nack(requeue=not message.raw_message.redelivered)
