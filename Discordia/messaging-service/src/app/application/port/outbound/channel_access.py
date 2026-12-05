from typing import Protocol
from uuid import UUID

from app.application.model.channel_access import ChannelAccess
from app.application.model.read_state import VisibleChannel


class ChannelAccessPort(Protocol):
    """Resuelve la autorización de un usuario sobre un canal.

    La implementación consulta a Server Service, dueño de canales, membresías y permisos.
    """

    async def authorize(self, channel_id: UUID, username: str) -> ChannelAccess: ...

    async def list_visible_channels(self, username: str) -> list[VisibleChannel]:
        """Canales de texto que el usuario ve en todos sus servidores."""
        ...
