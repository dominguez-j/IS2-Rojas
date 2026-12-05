from collections.abc import Callable
from datetime import UTC, datetime
from typing import Annotated
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import BaseModel, ConfigDict, Field, ValidationError

from app.adapter.inbound.messaging.raw_message import decode_raw
from app.application.port.outbound.expo_receipts import ExpoReceiptDispatch
from app.application.service.expo_receipt_dispatch import ExpoReceiptDispatcher
from app.application.service.expo_receipts import MAX_EXPO_RECEIPT_ATTEMPTS, ExpoReceiptWork
from app.core.logging import get_logger

log = get_logger(__name__)
_ROUTE = "expo.receipt.check.v1"
_EXCHANGE = RabbitExchange("notifications.expo.receipts", type=ExchangeType.DIRECT, durable=True)
_QUEUE = RabbitQueue(
    "notifications.expo.receipt.check.v1",
    routing_key=_ROUTE,
    durable=True,
    arguments={"x-delivery-limit": 5},
)
_WAIT_QUEUES = {
    seconds: RabbitQueue(
        f"{_QUEUE.name}.wait.{seconds}s",
        durable=True,
        arguments={
            "x-message-ttl": seconds * 1000,
            "x-dead-letter-exchange": _EXCHANGE.name,
            "x-dead-letter-routing-key": _ROUTE,
            "x-overflow": "reject-publish",
        },
    )
    for seconds in (900, 1800, 3600)
}


class ExpoReceiptCheck(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    taskId: UUID
    attempt: Annotated[int, Field(ge=1, le=MAX_EXPO_RECEIPT_ATTEMPTS)]


class ExpoReceiptMessaging:
    def __init__(
        self, broker: RabbitBroker, *, clock: Callable[[], datetime] | None = None
    ) -> None:
        self._broker = broker
        self._clock = clock or (lambda: datetime.now(UTC))

    async def setup(self) -> None:
        exchange = await self._broker.declare_exchange(_EXCHANGE)
        queue = await self._broker.declare_queue(_QUEUE)
        await queue.bind(exchange, routing_key=_ROUTE)
        for wait_queue in _WAIT_QUEUES.values():
            await self._broker.declare_queue(wait_queue)

    async def publish(self, dispatch: ExpoReceiptDispatch) -> None:
        remaining = (dispatch.next_attempt_at - self._clock()).total_seconds()
        body = ExpoReceiptCheck(taskId=dispatch.task_id, attempt=dispatch.attempt).model_dump_json()
        if remaining > 0:
            delay = next((seconds for seconds in _WAIT_QUEUES if remaining <= seconds), 3600)
            route = {"queue": _WAIT_QUEUES[delay].name}
        else:
            route = {"exchange": _EXCHANGE, "routing_key": _ROUTE}
        confirmed = await self._broker.publish(
            body.encode(),
            **route,
            persist=True,
            mandatory=True,
            content_type="application/json",
            message_id=f"{dispatch.task_id}:{dispatch.attempt}",
        )
        if confirmed is False:
            raise RuntimeError("Expo receipt dispatch was not confirmed")

    def register(
        self, runtime: Callable[[], tuple[ExpoReceiptWork, ExpoReceiptDispatcher] | None]
    ) -> None:
        @self._broker.subscriber(_QUEUE, ack_policy=AckPolicy.MANUAL, decoder=decode_raw)
        async def consume(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message, runtime)

    async def process(
        self,
        body: bytes,
        message: RabbitMessage,
        runtime: Callable[[], tuple[ExpoReceiptWork, ExpoReceiptDispatcher] | None],
    ) -> None:
        try:
            event = ExpoReceiptCheck.model_validate_json(body)
        except ValidationError:
            log.warning("push.expo.receipt_event_discarded", reason="invalid_contract")
            await message.ack()
            return

        try:
            dependencies = runtime()
            if dependencies is None:
                raise RuntimeError("Expo receipt processing is unavailable")
            work, dispatcher = dependencies
            await work.execute(event.taskId, event.attempt)
            await dispatcher.dispatch(event.taskId)
        except Exception as error:
            log.warning(
                "push.expo.receipt_event_interrupted",
                task_id=str(event.taskId),
                attempt=event.attempt,
                error_type=type(error).__name__,
            )
            await message.nack(requeue=True)
            return
        await message.ack()
