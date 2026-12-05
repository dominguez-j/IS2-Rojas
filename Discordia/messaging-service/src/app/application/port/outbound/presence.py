"""Puertos del estado de actividad."""

from collections.abc import Iterable, Sequence
from typing import Protocol

from app.application.model.presence import ChosenState, PresenceStatus


class PresenceStore(Protocol):
    """Estado compartido entre réplicas: conexiones vivas, estado elegido y último aviso."""

    async def add_connection(
        self, username: str, connection_id: str, expires_at: float
    ) -> None: ...

    async def refresh_connections(
        self, connections: Sequence[tuple[str, str]], expires_at: float
    ) -> None: ...

    async def remove_connection(self, username: str, connection_id: str) -> None: ...

    async def connected(self, usernames: Iterable[str], now: float) -> dict[str, bool]:
        """Si cada usuario tiene al menos una conexión vigente; descarta las vencidas."""
        ...

    async def chosen_states(self, usernames: Iterable[str]) -> dict[str, ChosenState | None]: ...

    async def save_chosen_state(self, username: str, state: ChosenState) -> None: ...

    async def swap_published(self, username: str, status: PresenceStatus) -> str | None:
        """Guarda el último estado avisado y devuelve el anterior, de forma atómica."""
        ...

    async def schedule_check(self, username: str, at: float) -> None: ...

    async def due_checks(self, now: float, limit: int) -> list[str]:
        """Usuarios a revisar y los retira de la agenda; otra réplica no los toma dos veces."""
        ...


class PresenceStateSource(Protocol):
    """Estado elegido en User Service, para usuarios de los que todavía no llegó el evento."""

    async def fetch(self, username: str) -> ChosenState | None: ...


class PresencePublisher(Protocol):
    """Avisa a los otros dispositivos del usuario y a quienes observan sus servidores."""

    async def publish(self, username: str) -> None: ...
