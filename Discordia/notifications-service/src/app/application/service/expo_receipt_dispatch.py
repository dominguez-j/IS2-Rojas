from asyncio import sleep, timeout
from collections.abc import Awaitable, Callable
from datetime import UTC, datetime
from uuid import UUID

from app.application.port.outbound.expo_receipts import ExpoReceiptDispatch, ExpoReceiptOutbox
from app.application.recovery_windows import run_recovery_windows
from app.core.logging import get_logger

log = get_logger(__name__)
_BATCH = 100


class ExpoReceiptDispatcher:
    def __init__(
        self,
        outbox: ExpoReceiptOutbox,
        publish: Callable[[ExpoReceiptDispatch], Awaitable[None]],
        *,
        clock: Callable[[], datetime] | None = None,
    ) -> None:
        self._outbox = outbox
        self._publish = publish
        self._clock = clock or (lambda: datetime.now(UTC))

    async def dispatch(self, task_id: UUID, *, recovery: bool = False) -> bool:
        dispatch = await self._outbox.claim_dispatch(task_id, self._clock(), recovery=recovery)
        if dispatch is None:
            return True
        try:
            async with timeout(10):
                await self._publish(dispatch)
        except Exception as error:
            await self._outbox.release_dispatch(dispatch)
            log.warning(
                "push.expo.receipt_dispatch_failed",
                task_id=str(task_id),
                attempt=dispatch.attempt,
                error_type=type(error).__name__,
            )
            return False
        await self._outbox.confirm_dispatch(dispatch, self._clock())
        return True

    async def recover(self) -> bool:
        cutoff = self._clock()
        exhausted = await self._outbox.close_unrecoverable(cutoff)
        for task_id in exhausted:
            log.warning(
                "push.expo.receipt_attempts_exhausted",
                task_id=str(task_id),
                reason="final_lease_expired",
            )

        cursor = None
        completed = True
        while tasks := await self._outbox.recovery_candidates(cutoff, cursor, _BATCH):
            for task_id in tasks:
                if not await self.dispatch(task_id, recovery=True):
                    completed = False
            cursor = tasks[-1]
        return completed

    async def run_recovery(self) -> None:
        def on_error(error: Exception) -> None:
            log.warning("push.expo.receipt_recovery_failed", error_type=type(error).__name__)

        await run_recovery_windows(
            self.recover, on_error, clock=lambda: self._clock().timestamp(), wait=sleep
        )
