from datetime import UTC, datetime
from uuid import UUID

from app.application.delivery import ClaimStatus, DeliveryOutcome, DeliveryResult
from app.application.errors import PermanentDeliveryError
from app.application.model.recovery_email import RecoveryEmailRequest
from app.application.port.outbound.delivery_repository import DeliveryRepository
from app.application.port.outbound.email_sender import EmailSender
from app.application.retry_policy import RetryPolicy


class SendRecoveryEmailService:
    def __init__(
        self,
        deliveries: DeliveryRepository,
        sender: EmailSender,
        retry_policy: RetryPolicy | None = None,
    ) -> None:
        self._deliveries = deliveries
        self._sender = sender
        self._retry_policy = retry_policy or RetryPolicy()

    async def execute(self, request: RecoveryEmailRequest) -> DeliveryResult:
        claim = await self._deliveries.claim(request)
        if claim.status == ClaimStatus.FINISHED:
            return DeliveryResult(DeliveryOutcome.FINISHED)
        if claim.status == ClaimStatus.BUSY:
            return DeliveryResult(DeliveryOutcome.BUSY)

        assert claim.attempt is not None
        attempt = claim.attempt
        if self._retry_policy.delivery_deadline(request.expires_at) <= datetime.now(UTC):
            await self._deliveries.mark_expired(request.message_id, attempt)
            return DeliveryResult(DeliveryOutcome.EXPIRED, attempt)
        try:
            provider_message_id = await self._sender.send_password_recovery(request)
        except PermanentDeliveryError as error:
            return DeliveryResult(DeliveryOutcome.FAILED, attempt, type(error).__name__)
        except Exception as error:
            outcome = (
                DeliveryOutcome.RETRY
                if self._retry_policy.delay_after(attempt) is not None
                else DeliveryOutcome.FAILED
            )
            return DeliveryResult(outcome, attempt, type(error).__name__)

        await self._deliveries.mark_sent(request.message_id, attempt, provider_message_id)
        return DeliveryResult(DeliveryOutcome.SENT, attempt)

    async def record_retry(
        self, message_id: UUID, attempt: int, error_code: str, retry_after: datetime
    ) -> None:
        await self._deliveries.mark_retry_pending(message_id, attempt, error_code, retry_after)

    async def record_failure(self, message_id: UUID, attempt: int, error_code: str) -> None:
        await self._deliveries.mark_failed(message_id, attempt, error_code)
