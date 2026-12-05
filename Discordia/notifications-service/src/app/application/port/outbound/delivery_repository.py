from datetime import datetime
from typing import Protocol
from uuid import UUID

from app.application.delivery import ClaimResult
from app.application.model.recovery_email import RecoveryEmailRequest


class DeliveryRepository(Protocol):
    async def claim(self, request: RecoveryEmailRequest) -> ClaimResult: ...

    async def mark_sent(self, message_id: UUID, attempt: int, provider_message_id: str) -> None: ...

    async def mark_retry_pending(
        self, message_id: UUID, attempt: int, error_code: str, retry_after: datetime
    ) -> None: ...

    async def mark_failed(self, message_id: UUID, attempt: int, error_code: str) -> None: ...

    async def mark_expired(self, message_id: UUID, attempt: int) -> None: ...
