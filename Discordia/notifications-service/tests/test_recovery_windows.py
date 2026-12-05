from unittest.mock import AsyncMock, Mock

import pytest

from app.application.recovery_windows import recovery_window_id, run_recovery_windows


class Finished(Exception):
    pass


async def test_recovery_retries_with_a_cap_and_resets_after_the_utc_boundary():
    now = 3600
    starts, waits = [], []
    error = ConnectionError()
    recover = AsyncMock(side_effect=[error, False, False, False, False, True, False, None])
    on_error = Mock()

    async def run():
        starts.append(now)
        return await recover()

    async def wait(delay):
        nonlocal now
        waits.append(delay)
        now += delay
        if len(waits) == 8:
            raise Finished

    with pytest.raises(Finished):
        await run_recovery_windows(run, on_error, clock=lambda: now, wait=wait)

    on_error.assert_called_once_with(error)
    assert waits == [120, 240, 480, 600, 600, 37_560, 120, 43_080]
    assert [recovery_window_id(start) for start in starts] == [0] * 6 + [1, 1]


async def test_recovery_rechecks_immediately_if_a_round_crosses_the_boundary():
    now = 43_199
    starts = []

    async def recover():
        nonlocal now
        starts.append(recovery_window_id(now))
        now += 2
        return True

    wait = AsyncMock(side_effect=[None, Finished])
    with pytest.raises(Finished):
        await run_recovery_windows(recover, Mock(), clock=lambda: now, wait=wait)

    assert starts == [0, 1]
    assert [call.args[0] for call in wait.await_args_list] == [0, 43_197]
