from datetime import datetime
from typing import Protocol
from uuid import UUID

from app.application.delivery import DeliveryResult
from app.application.model.recovery_email import RecoveryEmailRequest


class RecoveryEmailDelivery(Protocol):
    """Application operation offered to inbound notification adapters."""

    async def execute(self, request: RecoveryEmailRequest) -> DeliveryResult: ...

    async def record_retry(
        self, message_id: UUID, attempt: int, error_code: str, retry_after: datetime
    ) -> None: ...

    async def record_failure(self, message_id: UUID, attempt: int, error_code: str) -> None: ...
