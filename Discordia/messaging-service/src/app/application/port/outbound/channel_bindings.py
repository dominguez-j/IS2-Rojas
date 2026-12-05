"""Puerto para mantener los bindings de la cola local contra el exchange de eventos."""

from typing import Literal, Protocol
from uuid import UUID

BindingReason = Literal["subscription", "watch"]


class ChannelBindings(Protocol):
    """Bindings de canal que necesita la cola de esta instancia."""

    async def acquire(self, channel_id: UUID, *, reason: BindingReason) -> None:
        """Registra un interés local; crea el binding si es el primero."""
        ...

    async def release(self, channel_id: UUID, *, reason: BindingReason) -> None:
        """Libera un interés local; elimina el binding si ya no queda ninguno."""
        ...
