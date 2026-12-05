import asyncio
from collections.abc import Callable
from datetime import UTC, datetime
from typing import Literal
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import BaseModel, ValidationError

from app.adapter.inbound.messaging.consumer import decode_raw
from app.adapter.outbound.persistence.attachment_deletion_repository import (
    SqlAttachmentDeletionRepository,
)
from app.application.port.outbound.message_upload import AttachmentDeletionResults
from app.core.logging import get_logger

EXCHANGE = RabbitExchange("message.attachment-deletion.v1", type=ExchangeType.DIRECT, durable=True)
REQUEST_ROUTE = "message.attachment.deletion.requested.v1"
RESULT_ROUTE = "message.attachment.deletion.result.v1"
log = get_logger()


class DeletionResult(BaseModel):
    deletion_id: UUID
    upload_id: UUID
    result: Literal["COMPLETED", "FAILED"]


class AttachmentDeletionWorker:
    def __init__(
        self,
        broker: RabbitBroker,
        repository: SqlAttachmentDeletionRepository,
        *,
        replay_enabled: bool = False,
    ) -> None:
        self._broker = broker
        self._repository = repository
        self._replay_enabled = replay_enabled
        self._publications: set[asyncio.Task[None]] = set()

    def wake(self, message_id: UUID) -> None:
        if len(self._publications) >= 16:
            return
        task = asyncio.create_task(self._dispatch(message_id, None))
        self._publications.add(task)
        task.add_done_callback(self._publications.discard)

    async def recover_weekly(self) -> None:
        while True:
            try:
                cutoff, following = await self._repository.start_week()
                if cutoff is not None:
                    await self._dispatch(None, cutoff)
                delay = max(1, (following - datetime.now(UTC)).total_seconds())
            except Exception as failure:
                log.error("attachment_deletion_recovery_failed", error_type=type(failure).__name__)
                delay = 7 * 24 * 60 * 60
            await asyncio.sleep(delay)

    async def replay_confirmed(self, cutoff: datetime) -> None:
        await self._dispatch(None, cutoff, replay=True)

    async def _dispatch(
        self, message_id: UUID | None, cutoff: datetime | None, *, replay: bool = False
    ) -> None:
        weekly = cutoff is not None and not replay
        confirmed = True if replay else False if self._replay_enabled else None
        try:
            while True:
                batch = await self._repository.claim(message_id, cutoff, confirmed=confirmed)
                if weekly:
                    for row in batch:
                        log.warning(
                            "attachment_deletion_weekly_pending",
                            deletion_id=str(row.deletion_id),
                            upload_id=str(row.upload_id),
                            message_id=str(row.message_id),
                            publication_confirmed=row.confirmed_at is not None,
                        )
                if replay and batch:
                    log.info(
                        "attachment_deletion_replay_batch",
                        count=len(batch),
                        oldest_publication_at=min(
                            row.confirmed_at for row in batch if row.confirmed_at is not None
                        ).isoformat(),
                    )
                for row in batch:
                    async with asyncio.timeout(10):
                        confirmed = await self._broker.publish(
                            {
                                "deletion_id": str(row.deletion_id),
                                "message_id": str(row.message_id),
                                "upload_id": str(row.upload_id),
                                "actor_id": row.actor_id,
                                "scope_type": row.scope_type,
                                "scope_id": str(row.scope_id),
                            },
                            exchange=EXCHANGE,
                            routing_key=REQUEST_ROUTE,
                            mandatory=True,
                            persist=True,
                            content_type="application/json",
                            message_id=str(row.deletion_id),
                        )
                    if not confirmed:
                        raise RuntimeError("Unconfirmed deletion request")
                    await self._repository.confirm(row)
                if len(batch) < 20:
                    return
        except Exception as failure:
            event = (
                "attachment_deletion_replay_pending"
                if replay
                else "attachment_deletion_dispatch_pending"
            )
            log.warning(event, error_type=type(failure).__name__)

    async def close(self) -> None:
        tasks = list(self._publications)
        for task in tasks:
            task.cancel()
        await asyncio.gather(*tasks, return_exceptions=True)


def register_deletion_results(
    broker: RabbitBroker, repository: Callable[[], AttachmentDeletionResults]
) -> None:
    queue = RabbitQueue(
        "messaging.attachment-deletion.result.v1", durable=True, routing_key=RESULT_ROUTE
    )

    @broker.subscriber(
        queue, EXCHANGE, decoder=decode_raw, ack_policy=AckPolicy.MANUAL, include_in_schema=False
    )
    async def consume(body: bytes, message: RabbitMessage) -> None:
        try:
            result = DeletionResult.model_validate_json(body)
        except ValidationError:
            await message.nack(requeue=False)
            return
        try:
            updated = await repository().accept_result(
                result.deletion_id, result.upload_id, result.result
            )
        except Exception as failure:
            log.warning("attachment_deletion_result_pending", error_type=type(failure).__name__)
            await message.nack(requeue=False)
            return
        if updated and result.result == "FAILED":
            log.error(
                "attachment_deletion_failed",
                deletion_id=str(result.deletion_id),
                upload_id=str(result.upload_id),
            )
        await message.ack()
