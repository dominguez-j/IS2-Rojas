from datetime import UTC, datetime, timedelta
from uuid import uuid4

import pytest
from sqlalchemy.dialects import postgresql

from app.adapter.outbound.persistence.sqlalchemy_delivery_repository import (
    SqlAlchemyDeliveryRepository,
)
from app.application.delivery import ClaimStatus
from app.application.errors import LostDeliveryClaimError
from app.application.model.recovery_email import RecoveryEmailRequest


class FakeResult:
    def __init__(self, attempt: int | None = None, rowcount: int = 1) -> None:
        self.attempt = attempt
        self.rowcount = rowcount

    def scalar_one_or_none(self) -> int | None:
        return self.attempt


class FakeSession:
    def __init__(self, result: FakeResult, status: str = "SENDING") -> None:
        self.result = result
        self.status = status
        self.statement = None

    async def execute(self, statement):
        self.statement = statement
        return self.result

    async def scalar(self, _statement):
        return self.status


class FakeTransaction:
    def __init__(self, session: FakeSession) -> None:
        self.session = session

    async def __aenter__(self) -> FakeSession:
        return self.session

    async def __aexit__(self, *_args) -> None:
        pass


class FakeSessions:
    def __init__(self, result: FakeResult, status: str = "SENDING") -> None:
        self.session = FakeSession(result, status)

    def begin(self) -> FakeTransaction:
        return FakeTransaction(self.session)


@pytest.mark.asyncio
async def test_claim_uses_bound_values_and_returns_attempt() -> None:
    sessions = FakeSessions(FakeResult(attempt=1))
    repository = SqlAlchemyDeliveryRepository(sessions)
    username = "someone'; DROP TABLE email_deliveries; --"
    request = RecoveryEmailRequest(
        message_id=uuid4(),
        username=username,
        recipient="user@example.com",
        template_id="password-recovery",
        template_version=1,
        recovery_url="https://example.com/reset",
        expires_at=datetime.now(UTC) + timedelta(minutes=10),
    )

    claim = await repository.claim(request)
    compiled = sessions.session.statement.compile(dialect=postgresql.dialect())

    assert claim.status == ClaimStatus.ACQUIRED
    assert claim.attempt == 1
    assert username in compiled.params.values()
    assert username not in str(compiled)


@pytest.mark.asyncio
async def test_stale_attempt_cannot_mark_delivery_sent() -> None:
    sessions = FakeSessions(FakeResult(rowcount=0))
    repository = SqlAlchemyDeliveryRepository(sessions)

    with pytest.raises(LostDeliveryClaimError):
        await repository.mark_sent(uuid4(), 1, "provider-id")


@pytest.mark.asyncio
@pytest.mark.parametrize("status", ["SENT", "EXPIRED", "FAILED"])
async def test_republished_outbox_message_with_terminal_inbox_row_is_finished(
    status: str,
) -> None:
    sessions = FakeSessions(FakeResult(attempt=None), status=status)
    repository = SqlAlchemyDeliveryRepository(sessions)
    request = RecoveryEmailRequest(
        message_id=uuid4(),
        username="testuser",
        recipient="user@example.com",
        template_id="password-recovery",
        template_version=1,
        recovery_url="https://example.com/reset?token=secret",
        expires_at=datetime.now(UTC) + timedelta(minutes=10),
    )

    claim = await repository.claim(request)

    assert claim.status == ClaimStatus.FINISHED
    assert claim.attempt is None
