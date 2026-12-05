from collections.abc import Awaitable, Callable
from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.application.model.channel_access import ChannelAccess
from app.application.model.message import Message, MessagePage, MessageSearchPage, ReactionUpdate
from app.application.model.read_state import ChannelReadState, VisibleChannel


@dataclass(frozen=True, slots=True)
class SendChannelMessageCommand:
    channel_id: UUID
    author_username: str
    content: str
    nonce: UUID
    attachment_upload_id: UUID | None = None


@dataclass(frozen=True, slots=True)
class SubscribeChannelCommand:
    channel_id: UUID
    username: str
    after_seq: int | None = None
    after_change_seq: int | None = None


@dataclass(frozen=True, slots=True)
class SubscribeChannelResult:
    """Resultado de `subscribe`: delta de reconexión, si corresponde.

    `delta` incluye los borrados lógicos como tombstones, en orden cronológico. Si
    `resync_required` es verdadero el delta superó el tope y el cliente debe recargar por REST.
    """

    access: ChannelAccess
    resynced: bool = False
    delta: tuple[Message, ...] = ()
    resync_required: bool = False


@dataclass(frozen=True, slots=True)
class ListChannelHistoryCommand:
    channel_id: UUID
    username: str
    before: int | None = None
    after: int | None = None
    limit: int | None = None


@dataclass(frozen=True, slots=True)
class SearchChannelMessagesCommand:
    server_id: UUID
    username: str
    query: str | None = None
    author: str | None = None
    limit: int | None = None
    offset: int = 0


@dataclass(frozen=True, slots=True)
class DeleteChannelMessageCommand:
    message_id: UUID
    username: str


@dataclass(frozen=True, slots=True)
class EditChannelMessageCommand:
    message_id: UUID
    username: str
    content: str


@dataclass(frozen=True, slots=True)
class ToggleMessageReactionCommand:
    message_id: UUID
    username: str
    emoji: str


@dataclass(frozen=True, slots=True)
class MarkChannelReadCommand:
    channel_id: UUID
    username: str
    last_read_seq: int


@dataclass(frozen=True, slots=True)
class MarkServerReadCommand:
    server_id: UUID
    username: str


class SendChannelMessage(Protocol):
    """Caso de uso: enviar un mensaje a un canal de texto."""

    async def execute(self, command: SendChannelMessageCommand) -> Message: ...


class SubscribeChannel(Protocol):
    """Caso de uso: autorizar la suscripción en vivo y resolver el delta de reconexión."""

    async def execute(
        self,
        command: SubscribeChannelCommand,
        *,
        on_authorized: Callable[[ChannelAccess], Awaitable[None]] | None = None,
    ) -> SubscribeChannelResult: ...


class ListChannelHistory(Protocol):
    """Caso de uso: paginar el historial de un canal de texto."""

    async def execute(self, command: ListChannelHistoryCommand) -> MessagePage: ...


class SearchChannelMessages(Protocol):
    """Caso de uso: buscar mensajes en los canales visibles de un servidor."""

    async def execute(self, command: SearchChannelMessagesCommand) -> MessageSearchPage: ...


class ListReadStates(Protocol):
    """Caso de uso: posición de lectura del usuario en todos los canales que ve."""

    async def execute(self, username: str) -> list[ChannelReadState]: ...


class MarkChannelRead(Protocol):
    """Caso de uso: marcar un canal como leído hasta un mensaje."""

    async def execute(self, command: MarkChannelReadCommand) -> None: ...


class MarkServerRead(Protocol):
    """Caso de uso: marcar como leídos todos los canales que el usuario ve en un servidor."""

    async def execute(self, command: MarkServerReadCommand) -> None: ...


class ListWatchedChannels(Protocol):
    """Caso de uso: canales de los que una conexión recibe avisos de actividad."""

    async def execute(self, username: str) -> list[VisibleChannel]: ...


class DeleteChannelMessage(Protocol):
    """Caso de uso: eliminar un mensaje propio o moderar el de otro miembro."""

    async def execute(self, command: DeleteChannelMessageCommand) -> Message: ...


class PurgeChannelMessages(Protocol):
    """Caso de uso: purgar físicamente los mensajes de un canal eliminado."""

    async def execute(self, channel_id: UUID) -> int: ...


class EditChannelMessage(Protocol):
    """Caso de uso: editar el contenido de un mensaje propio."""

    async def execute(self, command: EditChannelMessageCommand) -> Message: ...


class ToggleMessageReaction(Protocol):
    """Caso de uso: agregar o quitar la reacción propia de un mensaje."""

    async def execute(self, command: ToggleMessageReactionCommand) -> ReactionUpdate: ...
