from app.application.model.dm_conversation import (
    canonical_pair,
    conversation_id_for,
)


def test_canonical_pair_orders_and_normalizes_usernames() -> None:
    assert canonical_pair(" Mateo ", "LUCIA") == ("lucia", "mateo")


def test_conversation_id_is_stable_for_the_same_pair_in_any_order() -> None:
    assert conversation_id_for("lucia", "mateo") == conversation_id_for("MATEO", "Lucia")
    assert conversation_id_for("lucia", "mateo") != conversation_id_for("lucia", "nico")
