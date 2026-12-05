from collections.abc import Callable
from datetime import UTC, datetime, timedelta

from faststream import AckPolicy
from faststream.rabbit import RabbitBroker, RabbitMessage
from pydantic import ValidationError

from app.adapter.inbound.messaging.contract import SendRecoveryEmailMessage
from app.adapter.inbound.messaging.raw_message import decode_raw
from app.adapter.inbound.messaging.topology import EmailTopology
from app.application.delivery import DeliveryOutcome
from app.application.port.inbound.recovery_email import RecoveryEmailDelivery
from app.application.retry_policy import RetryPolicy
from app.core.logging import get_logger

log = get_logger(__name__)


class RecoveryEmailConsumer:
    def __init__(
        self,
        broker: RabbitBroker,
        topology: EmailTopology,
        service_provider: Callable[[], RecoveryEmailDelivery],
        retry_policy: RetryPolicy,
    ) -> None:
        self._broker = broker
        self._topology = topology
        self._service_provider = service_provider
        self._retry_policy = retry_policy

    def register(self) -> None:
        @self._broker.subscriber(
            self._topology.queue,
            self._topology.exchange,
            ack_policy=AckPolicy.MANUAL,
            decoder=decode_raw,
            include_in_schema=False,
        )
        async def consume_recovery_email(body: bytes, message: RabbitMessage) -> None:
            await self.process(body, message)

    async def process(self, body: bytes, message: RabbitMessage) -> None:
        message_id = None
        try:
            try:
                contract = SendRecoveryEmailMessage.model_validate_json(body)
            except ValidationError:
                log.warning(
                    "email.recovery.discarded",
                    outcome="rejected",
                    reason="INVALID_CONTRACT",
                )
                await message.ack()
                return

            request = contract.to_request()
            message_id = str(request.message_id)
            log.info("email.recovery.received", message_id=message_id)
            service = self._service_provider()
            result = await service.execute(request)

            if result.outcome == DeliveryOutcome.BUSY:
                delay = self._retry_policy.delays_seconds[0]
                await self._publish_retry(body, message, delay, message_id)
                log.debug(
                    "email.recovery.deferred",
                    message_id=message_id,
                    outcome="retry",
                    reason="DELIVERY_BUSY",
                    delay_seconds=delay,
                )
            elif result.outcome == DeliveryOutcome.RETRY:
                assert result.attempt is not None and result.error_code is not None
                delay = self._retry_policy.delay_after(result.attempt)
                assert delay is not None
                retry_after = datetime.now(UTC) + timedelta(seconds=delay)
                await self._publish_retry(body, message, delay, str(request.message_id))
                await service.record_retry(
                    request.message_id, result.attempt, result.error_code, retry_after
                )
                log.warning(
                    "email.recovery.retry_scheduled",
                    message_id=message_id,
                    outcome="retry",
                    error_type=result.error_code,
                    attempt=result.attempt,
                    delay_seconds=delay,
                )
            elif result.outcome == DeliveryOutcome.FAILED:
                assert result.attempt is not None and result.error_code is not None
                await service.record_failure(request.message_id, result.attempt, result.error_code)
                log.error(
                    "email.recovery.failed",
                    message_id=message_id,
                    outcome="technical_failure",
                    error_type=result.error_code,
                    attempt=result.attempt,
                )
            elif result.outcome == DeliveryOutcome.SENT:
                log.info(
                    "email.recovery.smtp_accepted",
                    message_id=message_id,
                    outcome="success",
                    attempt=result.attempt,
                    message="SMTP accepted the recovery email and NS recorded SENT",
                )
            elif result.outcome == DeliveryOutcome.EXPIRED:
                log.info(
                    "email.recovery.expired",
                    message_id=message_id,
                    outcome="rejected",
                    reason="DELIVERY_DEADLINE_EXPIRED",
                    attempt=result.attempt,
                )
            else:
                log.debug("email.recovery.duplicate", message_id=message_id, outcome="ignored")

            await message.ack()
        except Exception as error:
            log.warning(
                "email.recovery.interrupted",
                message_id=message_id,
                outcome="retry",
                error_type=type(error).__name__,
            )
            await message.nack(requeue=True)

    async def _publish_retry(
        self, body: bytes, message: RabbitMessage, delay: int, message_id: str
    ) -> None:
        queue = self._topology.retry_queues[delay]
        await self._publish(
            body, message, queue.name, {"notification-retry-delay": delay}, message_id
        )

    async def _publish(
        self,
        body: bytes,
        message: RabbitMessage,
        queue_name: str,
        headers: dict[str, str | int],
        message_id: str | None = None,
    ) -> None:
        confirmation = await self._broker.publish(
            body,
            queue=queue_name,
            mandatory=True,
            persist=True,
            message_id=message_id or message.message_id,
            correlation_id=message.correlation_id,
            content_type="application/json",
            headers=headers,
        )
        if confirmation is False:
            raise RuntimeError("RabbitMQ did not confirm the forwarded email message")
