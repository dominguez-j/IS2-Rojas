from collections.abc import Collection
from dataclasses import dataclass
from uuid import UUID

from app.application.model.message import Message
from app.application.port.outbound.message_repository import MessageRepository


@dataclass(frozen=True, slots=True)
class InvestigationActivity:
    total_messages: int
    recent_messages: list[Message]


class InvestigationActivityService:
    """Consulta actividad de canales sin exponer el contenido ni conversaciones privadas."""

    def __init__(self, messages: MessageRepository) -> None:
        self._messages = messages

    async def execute(
        self,
        *,
        username: str | None,
        channel_ids: Collection[UUID],
        limit: int = 20,
    ) -> InvestigationActivity:
        total, recent = await self._messages.investigation_activity(
            username=username,
            channel_ids=channel_ids,
            limit=limit,
        )
        return InvestigationActivity(total_messages=total, recent_messages=recent)
