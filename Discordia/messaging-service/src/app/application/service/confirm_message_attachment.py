from datetime import datetime
from uuid import UUID

from app.application.port.outbound.message_upload import AttachmentConfirmations
from app.core.logging import get_logger

log = get_logger()


class ConfirmMessageAttachmentService:
    def __init__(self, repository: AttachmentConfirmations) -> None:
        self._repository = repository

    async def execute(self, upload_id: UUID, generation: int, confirmed_at: datetime) -> bool:
        """Apply the durable confirmation. Return False while the preparation is missing."""
        result = await self._repository.confirm_attachment(upload_id, generation, confirmed_at)
        if result == "CONFLICT":
            log.warning("attachment_confirmation_conflict", upload_id=str(upload_id))
        return result != "MISSING"
