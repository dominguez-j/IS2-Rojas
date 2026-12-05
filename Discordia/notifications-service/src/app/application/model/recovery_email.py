from dataclasses import dataclass
from datetime import datetime
from uuid import UUID


@dataclass(frozen=True, slots=True)
class RecoveryEmailRequest:
    message_id: UUID
    username: str
    recipient: str
    template_id: str
    template_version: int
    recovery_url: str
    expires_at: datetime
