from typing import Protocol


class DmContacts(Protocol):
    """Usuarios con los que alguien tiene una conversación directa."""

    async def contacts(self, username: str, limit: int) -> list[str]: ...
