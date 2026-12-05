from pathlib import Path
from typing import Self

from pydantic import Field, SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Runtime configuration loaded from environment variables."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    service_name: str = "notifications-service"
    environment: str = "development"
    host: str = "0.0.0.0"
    port: int = 8080
    log_level: str = "INFO"
    service_version: str = "unknown"
    rabbitmq_url: SecretStr = SecretStr("amqp://guest:guest@localhost:5672/")
    database_url: SecretStr = SecretStr(
        "postgresql://discordia_notifications:discordia@localhost:5432/discordia_notifications"
    )
    notifications_exchange: str = "notifications.commands"
    email_queue: str = "notifications.email.send.v1"
    email_routing_key: str = "email.send.v1"
    session_revoked_exchange: str = "auth.session.revoked.v1"
    session_revoked_queue: str = "notifications.auth.session.revoked.v1"
    session_revoked_ns_confirmation_exchange: str = "auth.session.revocation-applied.ns.v1"
    migration_path: Path = Path("migrations")
    smtp_host: str = "localhost"
    smtp_port: int = 1025
    smtp_username: str = ""
    smtp_password: SecretStr = SecretStr("")
    smtp_from_email: str = "no-reply@discordia.local"
    smtp_start_tls: bool = False
    push_installation_ttl_days: int = Field(default=15, ge=1, le=90)
    push_expo_enabled: bool = True
    expo_access_token: SecretStr | None = None
    expo_push_timeout_seconds: float = Field(default=5, gt=0, le=30)
    expo_push_concurrency: int = Field(default=4, ge=1, le=32)
    expo_receipt_recovery_enabled: bool = True
    push_web_enabled: bool = False
    web_push_vapid_private_key: SecretStr | None = None
    web_push_vapid_subject: str = "mailto:admin@discordia.local"
    push_dm_simulation_enabled: bool = False
    push_channel_simulation_enabled: bool = False
    push_call_enabled: bool = False
    voice_events_exchange: str = "voice.events"
    server_requests_exchange: str = "request-to.server"
    server_events_exchange: str = "server.events"

    @model_validator(mode="after")
    def validate_push(self) -> Self:
        if self.push_web_enabled and self.web_push_vapid_private_key is None:
            raise ValueError("WEB_PUSH_VAPID_PRIVATE_KEY is required for web push")
        return self
