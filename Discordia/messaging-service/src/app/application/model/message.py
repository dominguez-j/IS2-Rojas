from dataclasses import dataclass
from datetime import datetime
from uuid import UUID

from app.application.model.mentions import MentionToken

SCOPE_CHANNEL = "channel"
SCOPE_DM = "dm"


@dataclass(frozen=True, slots=True)
class MessageReaction:
    emoji: str
    usernames: tuple[str, ...]


@dataclass(frozen=True, slots=True)
class ReactionUpdate:
    message_id: UUID
    channel_id: UUID
    message_seq: int
    emoji: str
    usernames: tuple[str, ...]


@dataclass(frozen=True, slots=True)
class Message:
    """Mensaje persistido.

    `seq` ordena el historial y se asigna al insertar (BIGSERIAL global). `change_seq` es el
    cursor de cambios: avanza en cada alta, edición y borrado lógico sin alterar `seq`.
    """

    id: UUID
    scope_type: str
    scope_id: UUID
    author_username: str
    content: str
    created_at: datetime
    seq: int | None = None
    change_seq: int | None = None
    edited_at: datetime | None = None
    deleted_at: datetime | None = None
    deleted_by: str | None = None
    nonce: UUID | None = None
    # Metadata de menciones: los tokens se exponen para renderizar y `mention_recipients` se usa
    # solo al escribir para notificar y calcular menciones no leídas.
    mentions: tuple[MentionToken, ...] = ()
    mention_recipients: tuple[str, ...] = ()
    reactions: tuple[MessageReaction, ...] = ()
    attachment_upload_id: UUID | None = None
    attachment_filename: str | None = None
    attachment_confirmed: bool = False

    @property
    def is_deleted(self) -> bool:
        return self.deleted_at is not None


@dataclass(frozen=True, slots=True)
class MessageSearchPage:
    """Resultados de búsqueda y total de coincidencias para paginar."""

    items: tuple[Message, ...]
    total: int


@dataclass(frozen=True, slots=True)
class MessagePage:
    """Página de historial en orden cronológico ascendente.

    `next_before` y `next_after` son los cursores exclusivos para pedir la página anterior o
    posterior; son `None` cuando no hay más mensajes en esa dirección.
    """

    items: tuple[Message, ...]
    next_before: int | None
    next_after: int | None
