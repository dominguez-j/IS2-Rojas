from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from faststream.rabbit import RabbitBroker, TestRabbitBroker

from app.adapter.inbound.messaging.contract import SendRecoveryEmailMessage
from app.adapter.inbound.messaging.recovery_email import RecoveryEmailConsumer
from app.adapter.inbound.messaging.topology import email_topology
from app.application.delivery import DeliveryOutcome, DeliveryResult
from app.application.retry_policy import RetryPolicy
from app.core.config import Settings


def payload() -> bytes:
    message = SendRecoveryEmailMessage(
        message_id=uuid4(),
        correlation_id="testuser",
        recipient="user@example.com",
        template_id="password-recovery",
        template_version=1,
        recovery_url="https://example.com/reset?token=secret",
        expires_at=datetime.now(UTC) + timedelta(minutes=10),
    )
    return message.model_dump_json().encode()


def consumer_with_result(result: DeliveryResult):
    broker = SimpleNamespace(publish=AsyncMock(return_value=True))
    handler = SimpleNamespace(
        execute=AsyncMock(return_value=result),
        record_retry=AsyncMock(),
        record_failure=AsyncMock(),
    )
    message = SimpleNamespace(
        message_id="transport-id",
        correlation_id="request-trace-id",
        ack=AsyncMock(),
        nack=AsyncMock(),
    )
    topology = email_topology(Settings(_env_file=None), RetryPolicy())
    consumer = RecoveryEmailConsumer(broker, topology, lambda: handler, RetryPolicy())
    return consumer, broker, handler, message, topology


@pytest.mark.asyncio
async def test_retry_is_published_persistently_before_ack() -> None:
    consumer, broker, handler, message, topology = consumer_with_result(
        DeliveryResult(DeliveryOutcome.RETRY, 1, "SMTPTimeoutError")
    )
    body = payload()

    await consumer.process(body, message)

    broker.publish.assert_awaited_once()
    assert broker.publish.await_args.kwargs["queue"] == topology.retry_queues[60].name
    assert broker.publish.await_args.kwargs["persist"] is True
    assert broker.publish.await_args.kwargs["mandatory"] is True
    assert broker.publish.await_args.kwargs["correlation_id"] == "request-trace-id"
    handler.record_retry.assert_awaited_once()
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_permanent_failure_is_recorded_and_discarded_without_dead_queue() -> None:
    consumer, broker, handler, message, _ = consumer_with_result(
        DeliveryResult(DeliveryOutcome.FAILED, 1, "PermanentDeliveryError")
    )

    await consumer.process(payload(), message)

    broker.publish.assert_not_awaited()
    handler.record_failure.assert_awaited_once()
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_invalid_contract_is_discarded_without_inbox_claim() -> None:
    consumer, broker, handler, message, _ = consumer_with_result(
        DeliveryResult(DeliveryOutcome.SENT, 1)
    )

    await consumer.process(b"{invalid json", message)

    broker.publish.assert_not_awaited()
    handler.execute.assert_not_awaited()
    message.ack.assert_awaited_once()
    message.nack.assert_not_awaited()


@pytest.mark.asyncio
async def test_failed_inbox_record_requeues_instead_of_discarding() -> None:
    consumer, broker, handler, message, _ = consumer_with_result(
        DeliveryResult(DeliveryOutcome.FAILED, 1, "PermanentDeliveryError")
    )
    handler.record_failure.side_effect = RuntimeError("database unavailable")

    await consumer.process(payload(), message)

    broker.publish.assert_not_awaited()
    message.ack.assert_not_awaited()
    message.nack.assert_awaited_once_with(requeue=True)


@pytest.mark.asyncio
async def test_publish_failure_requeues_original_without_ack() -> None:
    consumer, broker, handler, message, _ = consumer_with_result(
        DeliveryResult(DeliveryOutcome.RETRY, 1, "SMTPTimeoutError")
    )
    broker.publish.side_effect = RuntimeError("broker unavailable")

    await consumer.process(payload(), message)

    handler.record_retry.assert_not_awaited()
    message.ack.assert_not_awaited()
    message.nack.assert_awaited_once_with(requeue=True)


@pytest.mark.asyncio
async def test_faststream_registration_decodes_json_in_adapter() -> None:
    broker = RabbitBroker()
    topology = email_topology(Settings(_env_file=None), RetryPolicy())
    handler = SimpleNamespace(
        execute=AsyncMock(return_value=DeliveryResult(DeliveryOutcome.SENT, 1)),
    )
    RecoveryEmailConsumer(broker, topology, lambda: handler, RetryPolicy()).register()

    async with TestRabbitBroker(broker) as test_broker:
        await test_broker.publish(
            payload(),
            exchange=topology.exchange,
            routing_key=topology.queue.routing_key,
        )

    handler.execute.assert_awaited_once()
