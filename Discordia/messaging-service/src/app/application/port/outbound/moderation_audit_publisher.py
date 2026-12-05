from typing import Protocol
from uuid import UUID

from app.application.model.message import Message


class ModerationAuditPublisher(Protocol):
    """Publica eventos de auditoría de moderación para Server Service.

    La implementación publica en RabbitMQ; un fallo del broker no rompe el borrado, que ya
    quedó persistido.
    """

    async def message_deleted(self, message: Message, *, server_id: UUID) -> None: ...
