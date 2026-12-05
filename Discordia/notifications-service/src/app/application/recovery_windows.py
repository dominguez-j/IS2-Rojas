from asyncio import sleep
from collections.abc import Awaitable, Callable
from time import time

from app.application.retry_policy import bounded_exponential_delay

_WINDOW_SECONDS = 12 * 60 * 60
_FIRST_RETRY_SECONDS = 120
_MAX_RETRY_SECONDS = 600


def recovery_window_id(timestamp: float) -> int:
    return int(timestamp) // _WINDOW_SECONDS


async def run_recovery_windows(
    recover: Callable[[], Awaitable[bool | None]],
    on_error: Callable[[Exception], None],
    *,
    clock: Callable[[], float] = time,
    wait: Callable[[float], Awaitable[None]] = sleep,
) -> None:
    """Start in the current UTC window. False retries, while True or None closes the round."""
    delay: float = _FIRST_RETRY_SECONDS
    while True:
        window = recovery_window_id(clock())
        try:
            completed = await recover()
        except Exception as error:
            on_error(error)
            completed = False
        if completed is False:
            await wait(delay)
            delay = bounded_exponential_delay(delay, _MAX_RETRY_SECONDS)
            continue
        delay = _FIRST_RETRY_SECONDS
        await wait(max(0, (window + 1) * _WINDOW_SECONDS - clock()))
