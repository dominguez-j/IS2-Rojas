from collections.abc import Collection, Mapping
from typing import Protocol
from uuid import UUID


class ReadStateRepository(Protocol):
    """Persistencia de hasta qué mensaje leyó cada usuario en cada canal."""

    async def find_last_read(self, username: str, channel_ids: Collection[UUID]) -> dict[UUID, int]:
        """Devuelve `last_read_seq` por canal; los canales sin fila no aparecen."""
        ...

    async def advance(self, username: str, channel_id: UUID, last_read_seq: int) -> None:
        """Guarda la posición sin retroceder: un pedido viejo no vuelve a marcar no leído."""
        ...

    async def advance_many(self, username: str, positions: Mapping[UUID, int]) -> None:
        """Como `advance`, para varios canales en una sola escritura."""
        ...
