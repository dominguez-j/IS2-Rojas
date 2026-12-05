"""Puerto para mantener los bindings de DM de la cola local."""

from typing import Protocol


class DmUserBindings(Protocol):
    """Bindings por username que necesita la cola de esta instancia."""

    async def acquire(self, username: str) -> None:
        """Registra un interés local; crea el binding si es el primero."""
        ...

    async def release(self, username: str) -> None:
        """Libera un interés local; elimina el binding si ya no queda ninguno."""
        ...
