from collections.abc import Collection
from typing import Protocol
from uuid import UUID

from app.application.model.message import Message, ReactionUpdate


class MessageEventPublisher(Protocol):
    """Difunde los eventos de mensajes a todas las instancias.

    La implementación publica en RabbitMQ y cada instancia entrega a sus sockets locales.
    """

    async def message_created(self, message: Message) -> None: ...

    async def mentions_created(
        self,
        message: Message,
        recipients: Collection[str],
        *,
        server_id: UUID,
    ) -> None: ...

    async def dm_message_created(self, message: Message, participants: tuple[str, str]) -> None: ...

    async def dm_message_updated(self, message: Message, participants: tuple[str, str]) -> None: ...

    async def dm_message_deleted(self, message: Message, participants: tuple[str, str]) -> None: ...

    async def message_updated(self, message: Message) -> None: ...

    async def message_deleted(self, message: Message) -> None: ...

    async def reaction_updated(self, reaction: ReactionUpdate) -> None: ...
