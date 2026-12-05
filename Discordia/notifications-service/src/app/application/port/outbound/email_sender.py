from typing import Protocol

from app.application.model.recovery_email import RecoveryEmailRequest


class EmailSender(Protocol):
    async def send_password_recovery(self, request: RecoveryEmailRequest) -> str: ...
