from dataclasses import replace
from datetime import UTC, datetime, timedelta
from json import dumps
from uuid import uuid4

import pytest
from pydantic import ValidationError

from app.adapter.inbound.messaging.contract import SendRecoveryEmailMessage
from app.application.delivery import ClaimResult, ClaimStatus, DeliveryOutcome
from app.application.errors import PermanentDeliveryError
from app.application.model.recovery_email import RecoveryEmailRequest
from app.application.retry_policy import RetryPolicy
from app.application.service.send_recovery_email import SendRecoveryEmailService


class FakeDeliveries:
    def __init__(self, claim: ClaimResult | None = None) -> None:
        self.claim_result = claim or ClaimResult(ClaimStatus.ACQUIRED, 1)
        self.sent: tuple | None = None
        self.retry: tuple | None = None
        self.failed: tuple | None = None
        self.expired: tuple | None = None

    async def claim(self, _request: RecoveryEmailRequest) -> ClaimResult:
        return self.claim_result

    async def mark_sent(self, message_id, attempt: int, provider_message_id: str) -> None:
        self.sent = (message_id, attempt, provider_message_id)

    async def mark_retry_pending(
        self, message_id, attempt: int, error_code: str, retry_after
    ) -> None:
        self.retry = (message_id, attempt, error_code, retry_after)

    async def mark_failed(self, message_id, attempt: int, error_code: str) -> None:
        self.failed = (message_id, attempt, error_code)

    async def mark_expired(self, message_id, attempt: int) -> None:
        self.expired = (message_id, attempt)


class FakeSender:
    def __init__(self, error: Exception | None = None) -> None:
        self.error = error
        self.calls = 0

    async def send_password_recovery(self, _request: RecoveryEmailRequest) -> str:
        self.calls += 1
        if self.error is not None:
            raise self.error
        return "provider-message-id"


def request() -> RecoveryEmailRequest:
    return RecoveryEmailRequest(
        message_id=uuid4(),
        username="testuser",
        recipient="user@example.com",
        template_id="password-recovery",
        template_version=1,
        recovery_url="https://example.com/reset?token=secret",
        expires_at=datetime.now(UTC) + timedelta(minutes=10),
    )


@pytest.mark.asyncio
async def test_sends_and_records_success() -> None:
    deliveries = FakeDeliveries()
    sender = FakeSender()
    message = request()

    result = await SendRecoveryEmailService(deliveries, sender).execute(message)

    assert result.outcome == DeliveryOutcome.SENT
    assert sender.calls == 1
    assert deliveries.sent == (message.message_id, 1, "provider-message-id")


@pytest.mark.asyncio
@pytest.mark.parametrize("claim_status", [ClaimStatus.BUSY, ClaimStatus.FINISHED])
async def test_non_owned_delivery_is_not_sent(claim_status: ClaimStatus) -> None:
    deliveries = FakeDeliveries(ClaimResult(claim_status))
    sender = FakeSender()

    result = await SendRecoveryEmailService(deliveries, sender).execute(request())

    assert result.outcome == DeliveryOutcome(claim_status)
    assert sender.calls == 0


@pytest.mark.asyncio
async def test_transient_failure_requests_retry_until_attempts_exhausted() -> None:
    sender = FakeSender(RuntimeError("smtp unavailable"))
    first = FakeDeliveries()
    last = FakeDeliveries(ClaimResult(ClaimStatus.ACQUIRED, 4))

    first_result = await SendRecoveryEmailService(first, sender).execute(request())
    last_result = await SendRecoveryEmailService(last, sender).execute(request())

    assert first_result.outcome == DeliveryOutcome.RETRY
    assert first_result.attempt == 1
    assert last_result.outcome == DeliveryOutcome.FAILED
    assert last_result.attempt == 4


@pytest.mark.asyncio
async def test_permanent_failure_skips_retry() -> None:
    result = await SendRecoveryEmailService(
        FakeDeliveries(), FakeSender(PermanentDeliveryError("rejected"))
    ).execute(request())
    assert result.outcome == DeliveryOutcome.FAILED


@pytest.mark.asyncio
async def test_expired_message_is_recorded_without_sending() -> None:
    deliveries = FakeDeliveries()
    sender = FakeSender()
    message = replace(request(), expires_at=datetime.now(UTC) + timedelta(seconds=59))

    result = await SendRecoveryEmailService(deliveries, sender).execute(message)

    assert result.outcome == DeliveryOutcome.EXPIRED
    assert sender.calls == 0
    assert deliveries.expired == (message.message_id, 1)


def test_recovery_policy_stops_one_minute_before_link_expiry() -> None:
    policy = RetryPolicy()
    expires_at = datetime.now(UTC) + timedelta(minutes=10)

    assert policy.delivery_deadline(expires_at) == expires_at - timedelta(minutes=1)
    assert [policy.delay_after(attempt) for attempt in range(1, 5)] == [60, 120, 240, None]


def test_inbound_contract_maps_legacy_correlation_field_to_username() -> None:
    payload = {
        "message_id": str(uuid4()),
        "correlation_id": "testuser",
        "recipient": "user@example.com",
        "template_id": "password-recovery",
        "template_version": 1,
        "recovery_url": "https://example.com/reset?token=secret",
        "expires_at": (datetime.now(UTC) + timedelta(minutes=10)).isoformat(),
    }

    message = SendRecoveryEmailMessage.model_validate(payload)

    assert message.to_request().username == "testuser"
    with pytest.raises(ValidationError):
        SendRecoveryEmailMessage.model_validate({**payload, "user_id": str(uuid4())})
    with pytest.raises(ValidationError, match="HTTPS"):
        SendRecoveryEmailMessage.model_validate({**payload, "recovery_url": "http://example.com"})

    local = SendRecoveryEmailMessage.model_validate(
        {**payload, "recovery_url": "http://localhost:8081/recover-password?token=secret"}
    )
    assert str(local.recovery_url).startswith("http://localhost:8081/")


def test_inbound_contract_accepts_users_outbox_json() -> None:
    event_id = uuid4()
    payload = {
        "message_id": str(event_id),
        "correlation_id": "testuser",
        "recipient": "user@example.com",
        "template_id": "password-recovery",
        "template_version": 1,
        "recovery_url": "https://example.com/reset?token=secret",
        "expires_at": "2026-10-02T12:10:00Z",
    }

    request_data = SendRecoveryEmailMessage.model_validate_json(dumps(payload)).to_request()

    assert request_data.message_id == event_id
    assert request_data.username == "testuser"
    assert request_data.expires_at == datetime(2026, 10, 2, 12, 10, tzinfo=UTC)
