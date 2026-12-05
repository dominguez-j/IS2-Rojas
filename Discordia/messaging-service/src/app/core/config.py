from pathlib import Path
from typing import Self

from pydantic import SecretStr, model_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Runtime configuration loaded from environment variables."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    service_name: str = "messaging-service"
    environment: str = "development"
    host: str = "0.0.0.0"
    port: int = 8080
    log_level: str = "INFO"
    database_url: SecretStr = SecretStr(
        "postgresql://discordia:discordia@localhost:5432/discordia_messaging"
    )
    rabbitmq_url: SecretStr = SecretStr("amqp://guest:guest@localhost:5672/")
    redis_url: SecretStr = SecretStr("redis://localhost:6379")
    messaging_events_exchange: str = "messaging.events.v2"
    chat_push_events_enabled: bool = True
    moderation_events_exchange: str = "messaging.moderation.events"
    server_events_exchange: str = "server.events"
    server_requests_exchange: str = "request-to.server"
    user_events_exchange: str = "users.events"
    voice_events_exchange: str = "voice.events"
    segmented_event_handling: bool = False
    event_handling_groups: list[str] | None = None
    channel_deleted_queue: str = "messaging.channel.deleted.v1"
    channel_deleted_routing_key: str = "channel.deleted.v1"
    migration_path: Path = Path("migrations")
    discordia_jwt_secret: SecretStr = SecretStr("dev-discordia-jwt-secret-change-me-32bytes")
    jwt_issuer: str = "https://gateway.discordia.local"
    server_service_uri: str = "http://localhost:8083"
    bis_message_upload_uri: str | None = None
    bis_message_download_enabled: bool = False
    bis_message_attachment_cleanup_enabled: bool = False
    bis_message_attachment_confirmation_enabled: bool = False
    bis_message_attachment_replay_enabled: bool = False
    bis_linked_attachment_deletion_enabled: bool = False
    user_service_uri: str = "http://localhost:8082"
    internal_service_secret: SecretStr = SecretStr("dev-internal-service-secret-change-me-32b")
    max_message_length: int = 2000
    max_subscriptions_per_connection: int = 100
    session_revoked_exchange: str = "auth.session.revoked.v1"
    session_revocation_fallback_seconds: float = 300.0
    channel_access_timeout_seconds: float = 10.0
    channel_access_cache_enabled: bool = False
    channel_access_cache_ttl_seconds: float = 30.0
    channel_access_cache_stale_if_error_seconds: float = 300.0
    channel_access_cache_revision_ttl_seconds: float = 86400.0
    channel_access_cache_key_prefix: str = "messaging:auth"
    channel_access_cache_redis_url: SecretStr | None = None
    # Estado de actividad: conexiones vivas en Redis, renovadas por cada réplica.
    presence_enabled: bool = True
    presence_key_prefix: str = "messaging:presence"
    presence_connection_ttl_seconds: float = 60.0
    presence_refresh_seconds: float = 20.0
    presence_offline_grace_seconds: float = 10.0
    presence_sweep_seconds: float = 5.0
    authorization_events_queue: str = "messaging.authorization.changed.v1"
    authorization_changed_routing_key: str = "server.authorization.changed.v1"
    resync_limit: int = 200
    history_default_limit: int = 50
    history_max_limit: int = 100
    search_default_limit: int = 20
    search_max_limit: int = 50

    @model_validator(mode="after")
    def require_segmented_groups(self) -> Self:
        if self.segmented_event_handling and self.event_handling_groups is None:
            raise ValueError("EVENT_HANDLING_GROUPS is required in segmented mode")
        return self

    @model_validator(mode="after")
    def validate_channel_access_cache(self) -> Self:
        if self.channel_access_cache_ttl_seconds <= 0:
            raise ValueError("CHANNEL_ACCESS_CACHE_TTL_SECONDS must be greater than zero")
        if self.channel_access_cache_stale_if_error_seconds < 0:
            raise ValueError("CHANNEL_ACCESS_CACHE_STALE_IF_ERROR_SECONDS cannot be negative")
        entry_retention = (
            self.channel_access_cache_ttl_seconds + self.channel_access_cache_stale_if_error_seconds
        )
        if self.channel_access_cache_revision_ttl_seconds <= entry_retention:
            raise ValueError(
                "CHANNEL_ACCESS_CACHE_REVISION_TTL_SECONDS must exceed the entry retention"
            )
        if not self.channel_access_cache_key_prefix.strip():
            raise ValueError("CHANNEL_ACCESS_CACHE_KEY_PREFIX cannot be blank")
        if not self.authorization_events_queue.strip():
            raise ValueError("AUTHORIZATION_EVENTS_QUEUE cannot be blank")
        if not self.authorization_changed_routing_key.strip():
            raise ValueError("AUTHORIZATION_CHANGED_ROUTING_KEY cannot be blank")
        return self

    @model_validator(mode="after")
    def validate_session_revocation(self) -> Self:
        if self.session_revocation_fallback_seconds <= 0:
            raise ValueError("SESSION_REVOCATION_FALLBACK_SECONDS must be greater than zero")
        if not self.session_revoked_exchange.strip():
            raise ValueError("SESSION_REVOKED_EXCHANGE cannot be blank")
        return self


settings = Settings()
