from collections.abc import Callable
from datetime import UTC, datetime, timedelta
from uuid import UUID

from app.application.port.outbound.expo_receipts import (
    ExpoReceiptClaim,
    ExpoReceiptLookupError,
    ExpoReceiptReader,
    ExpoReceiptResolution,
    ExpoReceiptStore,
    ExpoReceiptTask,
)
from app.application.retry_policy import bounded_exponential_delay
from app.core.logging import get_logger

log = get_logger(__name__)

_FIRST_DELAY = timedelta(minutes=15)
_MAX_DELAY = timedelta(minutes=60)
_RETENTION = timedelta(hours=24)
MAX_EXPO_RECEIPT_ATTEMPTS = 5


def new_expo_receipt_task(
    ticket_id: str, destination_id: UUID, generation: UUID, accepted_at: datetime
) -> ExpoReceiptTask:
    return ExpoReceiptTask(
        ticket_id,
        destination_id,
        generation,
        accepted_at + _FIRST_DELAY,
        accepted_at + _RETENTION,
    )


class ExpoReceiptWork:
    def __init__(
        self,
        store: ExpoReceiptStore,
        reader: ExpoReceiptReader,
        *,
        clock: Callable[[], datetime] | None = None,
    ) -> None:
        self._store = store
        self._reader = reader
        self._clock = clock or (lambda: datetime.now(UTC))

    async def execute(self, task_id: UUID, attempt: int) -> None:
        claim = await self._store.claim(task_id, attempt, self._clock())
        if claim is None:
            return
        try:
            receipts = await self._reader.get_receipts([claim.ticket_id])
        except ExpoReceiptLookupError as error:
            if error.retryable:
                await self._retry(claim, error.code)
            else:
                await self._store.finish(claim, "failed", self._clock())
            return

        outcome = receipts.get(claim.ticket_id)
        if outcome is None:
            await self._retry(claim, "missing_receipt")
        else:
            await self._store.finish(claim, outcome, self._clock())

    async def _retry(self, claim: ExpoReceiptClaim, reason: str) -> None:
        now = self._clock()
        delay = bounded_exponential_delay(
            _FIRST_DELAY.total_seconds(), _MAX_DELAY.total_seconds(), claim.attempt
        )
        next_attempt_at = now + timedelta(seconds=delay)
        if claim.attempt < MAX_EXPO_RECEIPT_ATTEMPTS and next_attempt_at < claim.expires_at:
            await self._store.reschedule(claim, next_attempt_at, now)
            return

        outcome: ExpoReceiptResolution = (
            "exhausted" if claim.attempt >= MAX_EXPO_RECEIPT_ATTEMPTS else "expired"
        )
        if await self._store.finish(claim, outcome, now) and outcome == "exhausted":
            log.warning(
                "push.expo.receipt_attempts_exhausted",
                task_id=str(claim.task_id),
                attempt=claim.attempt,
                reason=reason,
            )
