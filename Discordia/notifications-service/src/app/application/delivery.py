from dataclasses import dataclass
from enum import StrEnum


class ClaimStatus(StrEnum):
    ACQUIRED = "ACQUIRED"
    BUSY = "BUSY"
    FINISHED = "FINISHED"


@dataclass(frozen=True, slots=True)
class ClaimResult:
    status: ClaimStatus
    attempt: int | None = None


class DeliveryOutcome(StrEnum):
    SENT = "SENT"
    EXPIRED = "EXPIRED"
    BUSY = "BUSY"
    FINISHED = "FINISHED"
    RETRY = "RETRY"
    FAILED = "FAILED"


@dataclass(frozen=True, slots=True)
class DeliveryResult:
    outcome: DeliveryOutcome
    attempt: int | None = None
    error_code: str | None = None
