from dataclasses import dataclass
from datetime import datetime, timedelta


def bounded_exponential_delay(delay: float, maximum: float, doublings: int = 1) -> float:
    return min(delay * 2**doublings, maximum)


@dataclass(frozen=True, slots=True)
class RetryPolicy:
    delays_seconds: tuple[int, ...] = (60, 120, 240)
    expiry_margin: timedelta = timedelta(minutes=1)

    def delay_after(self, attempt: int) -> int | None:
        """Return the wait after a failed attempt; None means attempts are exhausted."""
        if 1 <= attempt <= len(self.delays_seconds):
            return self.delays_seconds[attempt - 1]
        return None

    def delivery_deadline(self, link_expires_at: datetime) -> datetime:
        return link_expires_at - self.expiry_margin
