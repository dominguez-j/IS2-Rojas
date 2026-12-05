from dataclasses import dataclass
from uuid import UUID

ADMINISTRATOR = "administrator"
VIEW_CHANNELS_PERMISSION = "view_channels"
SEND_MESSAGES_PERMISSION = "send_messages"
MANAGE_MESSAGES_PERMISSION = "manage_messages"
ADD_REACTIONS_PERMISSION = "add_reactions"


@dataclass(frozen=True, slots=True)
class ChannelAccess:
    """Autorización resuelta por Server Service para un usuario sobre un canal."""

    channel_id: UUID
    server_id: UUID
    type: str
    permissions: frozenset[str]
    blocked_words: frozenset[str] = frozenset()

    def grants(self, permission: str) -> bool:
        """`administrator` concede el catálogo completo, igual que en Server Service."""
        return ADMINISTRATOR in self.permissions or permission in self.permissions
