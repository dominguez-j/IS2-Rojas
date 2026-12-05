from datetime import datetime
from ipaddress import ip_address
from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, EmailStr, Field, HttpUrl, field_validator

from app.application.model.recovery_email import RecoveryEmailRequest


def _is_loopback_host(host: str | None) -> bool:
    if host is None:
        return False
    normalized = host.removeprefix("[").removesuffix("]").rstrip(".").lower()
    if normalized == "localhost" or normalized.endswith(".localhost"):
        return True
    try:
        return ip_address(normalized).is_loopback
    except ValueError:
        return False


class SendRecoveryEmailMessage(BaseModel):
    """Version 1 of the producer's email.send.v1 payload."""

    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True)

    message_id: UUID
    correlation_id: str = Field(min_length=1, max_length=100)
    recipient: EmailStr
    template_id: Literal["password-recovery"]
    template_version: Literal[1]
    recovery_url: HttpUrl = Field(max_length=2048)
    expires_at: datetime

    @field_validator("recovery_url")
    @classmethod
    def require_https(cls, value: HttpUrl) -> HttpUrl:
        if value.scheme != "https" and not (
            value.scheme == "http" and _is_loopback_host(value.host)
        ):
            raise ValueError("recovery_url must use HTTPS except for local loopback development")
        return value

    @field_validator("expires_at")
    @classmethod
    def require_timezone(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("expires_at must include a timezone")
        return value

    def to_request(self) -> RecoveryEmailRequest:
        return RecoveryEmailRequest(
            message_id=self.message_id,
            username=self.correlation_id,
            recipient=str(self.recipient),
            template_id=self.template_id,
            template_version=self.template_version,
            recovery_url=str(self.recovery_url),
            expires_at=self.expires_at,
        )
