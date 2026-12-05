from dataclasses import dataclass
from uuid import UUID


@dataclass(frozen=True, slots=True)
class VisibleChannel:
    """Canal de texto que el usuario puede ver, según Server Service."""

    channel_id: UUID
    server_id: UUID


@dataclass(frozen=True, slots=True)
class ChannelReadState:
    """Posición de lectura de un usuario en un canal.

    `last_seq` es el último mensaje vigente de otro autor (0 si no hay): los propios no cuentan
    como no leídos.
    """

    channel_id: UUID
    server_id: UUID
    last_seq: int
    last_read_seq: int
    mention_count: int = 0

    @property
    def has_unread(self) -> bool:
        return self.last_seq > self.last_read_seq

    @property
    def has_mention(self) -> bool:
        return self.mention_count > 0
