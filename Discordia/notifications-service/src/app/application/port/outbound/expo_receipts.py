from collections.abc import Sequence
from dataclasses import dataclass
from datetime import datetime
from typing import Literal, Protocol
from uuid import UUID

type ExpoReceiptOutcome = Literal["accepted", "device_not_registered", "failed"]
type ExpoReceiptResolution = Literal[
    "accepted", "device_not_registered", "failed", "exhausted", "expired"
]


class ExpoReceiptLookupError(Exception):
    def __init__(self, code: str, *, retryable: bool) -> None:
        self.code = code
        self.retryable = retryable
        super().__init__(code)


class ExpoReceiptReader(Protocol):
    async def get_receipts(self, ticket_ids: Sequence[str]) -> dict[str, ExpoReceiptOutcome]: ...


@dataclass(frozen=True, slots=True)
class ExpoReceiptTask:
    ticket_id: str
    destination_id: UUID
    generation: UUID
    next_attempt_at: datetime
    expires_at: datetime


@dataclass(frozen=True, slots=True)
class ExpoReceiptClaim:
    task_id: UUID
    ticket_id: str
    token: UUID
    attempt: int
    expires_at: datetime


@dataclass(frozen=True, slots=True)
class ExpoReceiptDispatch:
    task_id: UUID
    attempt: int
    next_attempt_at: datetime
    token: UUID


class ExpoReceiptStore(Protocol):
    async def stage(self, task: ExpoReceiptTask) -> UUID | None: ...

    async def claim(
        self, task_id: UUID, attempt: int, now: datetime
    ) -> ExpoReceiptClaim | None: ...

    async def reschedule(
        self, claim: ExpoReceiptClaim, next_attempt_at: datetime, now: datetime
    ) -> bool: ...

    async def finish(
        self, claim: ExpoReceiptClaim, outcome: ExpoReceiptResolution, now: datetime
    ) -> bool: ...


class ExpoReceiptOutbox(Protocol):
    async def claim_dispatch(
        self, task_id: UUID, now: datetime, *, recovery: bool
    ) -> ExpoReceiptDispatch | None: ...

    async def confirm_dispatch(self, dispatch: ExpoReceiptDispatch, now: datetime) -> None: ...

    async def release_dispatch(self, dispatch: ExpoReceiptDispatch) -> None: ...

    async def recovery_candidates(
        self, now: datetime, after: UUID | None, limit: int
    ) -> list[UUID]: ...

    async def close_unrecoverable(self, now: datetime) -> list[UUID]: ...
