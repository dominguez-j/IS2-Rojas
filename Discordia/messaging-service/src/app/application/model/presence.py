"""Estado de actividad visible: combina la conexión con el estado que elige el usuario."""

from typing import Literal

# Lo que User Service guarda como elección del usuario (manual o ausente por inactividad).
ChosenState = Literal["ONLINE", "IDLE", "DO_NOT_DISTURB", "HIDDEN"]
# Lo que ven los demás.
PresenceStatus = Literal["online", "idle", "do-not-disturb", "offline"]

CHOSEN_STATES: frozenset[str] = frozenset({"ONLINE", "IDLE", "DO_NOT_DISTURB", "HIDDEN"})


def visible_status(connected: bool, chosen: ChosenState | None) -> PresenceStatus:
    """Sin conexión, o en Invisible, el usuario figura desconectado para los demás.

    Si no se conoce el estado elegido (no llegó el evento y User Service no respondió), también:
    mostrarlo en línea expondría a un usuario que eligió Invisible.
    """
    if not connected or chosen is None or chosen == "HIDDEN":
        return "offline"
    if chosen == "IDLE":
        return "idle"
    if chosen == "DO_NOT_DISTURB":
        return "do-not-disturb"
    return "online"
