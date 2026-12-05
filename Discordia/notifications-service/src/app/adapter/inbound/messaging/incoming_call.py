from collections.abc import Callable
from typing import Annotated, Literal, Self
from uuid import UUID

from faststream import AckPolicy
from faststream.rabbit import ExchangeType, RabbitBroker, RabbitExchange, RabbitMessage, RabbitQueue
from pydantic import (
    AwareDatetime,
    BaseModel,
    ConfigDict,
    StringConstraints,
    ValidationError,
    model_validator,
)

from app.adapter.inbound.messaging.raw_message import decode_raw
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.service.incoming_call_push import SendIncomingCallPush
from app.core.logging import get_logger

log = get_logger(__name__)
ROUTING_KEY = "voice.push.call-ringing.v1"
QUEUE = RabbitQueue(
    "notifications.voice.call-ringing.v1",
    routing_key=ROUTING_KEY,
    durable=True,
    arguments={"x-delivery-limit": 5},
)
Username = Annotated[str, StringConstraints(pattern=r"^[a-z0-9._-]{3,22}$")]


class RingingPayload(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    callId: UUID
    caller: Username
    recipient: Username
    video: bool
    occurredAt: AwareDatetime
    expiresAt: AwareDatetime


class IncomingCallEvent(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)

    eventId: UUID
    source: Literal["voice"]
    type: Literal["call-ringing"]
    version: Literal[1]
    payload: RingingPayload

    @model_validator(mode="after")
    def check_identity_and_deadline(self) -> Self:
        if self.eventId != self.payload.callId:
            raise ValueError("eventId must equal callId")
        if self.payload.expiresAt <= self.payload.occurredAt:
            raise ValueError("expiresAt must be after occurredAt")
        if self.payload.caller == self.payload.recipient:
            raise ValueError("caller and recipient must differ")
        return self


class IncomingCallConsumer:
    def __init__(self, service: Callable[[], SendIncomingCallPush | None]) -> None:
        self._service = service

    def register(self, broker: RabbitBroker, exchange_name: str) -> None:
        exchange = RabbitExchange(exchange_name, type=ExchangeType.TOPIC, durable=True)

        @broker.subscriber(QUEUE, exchange, ack_policy=AckPolicy.MANUAL, decoder=decode_raw)
        async def consume(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        try:
            event = IncomingCallEvent.model_validate_json(body)
        except ValidationError:
            log.warning("push.call.discarded", reason="invalid_contract")
            await message.ack()
            return

        payload = event.payload
        try:
            service = self._service()
            if service is None:
                raise RuntimeError("Incoming call push service is unavailable")
            await service.execute(
                IncomingCallPush(
                    payload.callId,
                    payload.caller,
                    payload.recipient,
                    payload.video,
                    payload.expiresAt,
                )
            )
        except Exception as error:
            log.warning(
                "push.call.interrupted",
                call_id=str(payload.callId),
                error_type=type(error).__name__,
            )
            await message.nack(requeue=True)
            return
        await message.ack()
