from dataclasses import dataclass
from datetime import datetime
from uuid import NAMESPACE_URL, UUID, uuid5

from app.application.model.message import Message


def canonical_pair(first: str, second: str) -> tuple[str, str]:
    """Par ordenado y en minúsculas que identifica la conversación sin importar quién escribe."""
    low, high = sorted((first.strip().lower(), second.strip().lower()))
    return low, high


def conversation_id_for(first: str, second: str) -> UUID:
    """Id determinístico: el mismo par de usernames produce siempre la misma conversación."""
    low, high = canonical_pair(first, second)
    return uuid5(NAMESPACE_URL, f"discordia:dm:{low}:{high}")


@dataclass(frozen=True, slots=True)
class DmConversation:
    id: UUID
    user_low: str
    user_high: str
    created_at: datetime

    def includes(self, username: str) -> bool:
        normalized = username.strip().lower()
        return normalized in (self.user_low, self.user_high)

    def other_participant(self, username: str) -> str:
        normalized = username.strip().lower()
        return self.user_high if normalized == self.user_low else self.user_low


@dataclass(frozen=True, slots=True)
class DmConversationSummary:
    """Conversación con lo necesario para el listado del usuario."""

    conversation: DmConversation
    other_username: str
    last_message: Message | None
    last_seq: int
    last_read_seq: int
    unread_count: int

    @property
    def has_unread(self) -> bool:
        return self.unread_count > 0
