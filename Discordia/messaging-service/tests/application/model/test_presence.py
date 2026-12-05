"""Tests del estado de actividad visible."""

import pytest

from app.application.model.presence import visible_status


@pytest.mark.parametrize(
    ("connected", "chosen", "expected"),
    [
        (True, "ONLINE", "online"),
        (True, "IDLE", "idle"),
        (True, "DO_NOT_DISTURB", "do-not-disturb"),
        (True, "HIDDEN", "offline"),
        (True, None, "offline"),
        (False, "ONLINE", "offline"),
        (False, "DO_NOT_DISTURB", "offline"),
    ],
)
def test_combines_connection_and_chosen_state(connected, chosen, expected) -> None:
    assert visible_status(connected, chosen) == expected
