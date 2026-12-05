import asyncio
from collections.abc import Callable
from datetime import UTC, datetime

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue

from app.adapter.inbound.messaging.attachment_deletion import AttachmentDeletionWorker
from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.messaging.attachment_confirmation_contract import (
    AttachmentConfirmationReplayClosed,
)
from app.adapter.messaging.topology import attachment_upload_exchange
from app.adapter.outbound.persistence.attachment_replay_repository import (
    BATCH_SIZE,
    SqlAttachmentReplayRepository,
)
from app.core.logging import get_logger

REQUEST_ROUTE = "message.attachment.upload.replay.requested.v1"
CLOSED_ROUTE = "message.attachment.upload.replay.closed.v1"
REQUEST_EXCHANGE = RabbitExchange(
    "message.attachment-upload-replay.v1", type=ExchangeType.DIRECT, durable=True
)
WINDOW_SECONDS = 12 * 60 * 60
log = get_logger()


class AttachmentReplayWorker:
    def __init__(
        self,
        broker: RabbitBroker,
        repository: SqlAttachmentReplayRepository,
        deletion_worker: AttachmentDeletionWorker | None,
        *,
        confirmations_enabled: bool,
    ) -> None:
        self._broker = broker
        self._repository = repository
        self._deletion_worker = deletion_worker
        self._confirmations_enabled = confirmations_enabled

    async def recover(self) -> None:
        while True:
            try:
                cutoff, following = await self._repository.start_window()
                if cutoff is not None:
                    jobs = []
                    if self._confirmations_enabled:
                        jobs.append(self._dispatch_confirmations(cutoff))
                    if self._deletion_worker is not None:
                        jobs.append(self._deletion_worker.replay_confirmed(cutoff))
                    await asyncio.gather(*jobs)
                delay = max(1, (following - datetime.now(UTC)).total_seconds())
            except Exception as failure:
                log.error("attachment_replay_window_failed", error_type=type(failure).__name__)
                delay = WINDOW_SECONDS
            await asyncio.sleep(delay)

    async def _dispatch_confirmations(self, cutoff: datetime) -> None:
        try:
            while True:
                batch = await self._repository.claim_confirmations(cutoff)
                if batch:
                    log.info(
                        "attachment_confirmation_replay_batch",
                        count=len(batch),
                        oldest_eligible_at=min(row.eligible_at for row in batch).isoformat(),
                    )
                for row in batch:
                    upload_id = str(row.upload_id)
                    async with asyncio.timeout(10):
                        confirmed = await self._broker.publish(
                            {
                                "event_type": "MessageAttachmentUploadReplayRequested.v1",
                                "upload_id": upload_id,
                            },
                            exchange=REQUEST_EXCHANGE,
                            routing_key=REQUEST_ROUTE,
                            mandatory=True,
                            persist=True,
                            content_type="application/json",
                            message_id=upload_id,
                        )
                    if not confirmed:
                        raise RuntimeError("Unconfirmed attachment replay request")
                    await self._repository.mark_requested(row, cutoff)
                if len(batch) < BATCH_SIZE:
                    return
        except Exception as failure:
            log.warning("attachment_confirmation_replay_pending", error_type=type(failure).__name__)


def register_replay_closures(
    broker: RabbitBroker, repository_provider: Callable[[], SqlAttachmentReplayRepository]
) -> None:
    queue = RabbitQueue(
        "messaging.attachment-upload.replay.closed.v1", durable=True, routing_key=CLOSED_ROUTE
    )

    @broker.subscriber(
        queue,
        attachment_upload_exchange(),
        decoder=decode_raw,
        ack_policy=AckPolicy.MANUAL,
        no_reply=True,
        include_in_schema=False,
    )
    async def consume(body: bytes, message: RabbitMessage) -> None:
        try:
            event = AttachmentConfirmationReplayClosed.model_validate_json(body)
            if message.raw_message.message_id != str(event.upload_id):
                raise ValueError("Invalid AMQP message_id")
        except ValueError:
            log.warning("attachment_replay_closure_invalid")
            await message.nack(requeue=False)
            return

        try:
            await repository_provider().mark_closed(event.upload_id)
        except Exception as failure:
            log.warning(
                "attachment_replay_closure_pending",
                upload_id=str(event.upload_id),
                error_type=type(failure).__name__,
            )
            await message.nack(requeue=not message.raw_message.redelivered)
            return
        await message.ack()
