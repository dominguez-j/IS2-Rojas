import pytest
from pydantic import ValidationError

from app.core.config import Settings

_ENV_KEYS = (
    "SERVICE_NAME",
    "ENVIRONMENT",
    "HOST",
    "PORT",
    "LOG_LEVEL",
    "DATABASE_URL",
    "RABBITMQ_URL",
    "SESSION_REVOKED_EXCHANGE",
    "SESSION_REVOCATION_FALLBACK_SECONDS",
    "CHANNEL_ACCESS_CACHE_REVISION_TTL_SECONDS",
)


def test_settings_defaults(monkeypatch) -> None:
    for key in _ENV_KEYS:
        monkeypatch.delenv(key, raising=False)

    settings = Settings(_env_file=None)

    assert settings.service_name == "messaging-service"
    assert settings.port == 8080
    assert settings.migration_path.name == "migrations"
    assert settings.database_url.get_secret_value().startswith("postgresql://")
    assert settings.resync_limit == 200
    assert settings.history_default_limit == 50
    assert settings.history_max_limit == 100
    assert settings.messaging_events_exchange == "messaging.events.v2"
    assert settings.user_service_uri == "http://localhost:8082"
    assert settings.session_revoked_exchange == "auth.session.revoked.v1"
    assert settings.session_revocation_fallback_seconds == 300.0
    assert settings.channel_access_cache_revision_ttl_seconds == 86400.0


def test_jwt_secret_uses_the_shared_gateway_variable(monkeypatch) -> None:
    monkeypatch.setenv("DISCORDIA_JWT_SECRET", "x" * 32)

    settings = Settings(_env_file=None)

    assert settings.discordia_jwt_secret.get_secret_value() == "x" * 32


def test_download_authority_does_not_require_a_files_upload_uri(monkeypatch) -> None:
    monkeypatch.setenv("BIS_MESSAGE_DOWNLOAD_ENABLED", "true")
    monkeypatch.delenv("BIS_MESSAGE_UPLOAD_URI", raising=False)

    settings = Settings(_env_file=None)

    assert settings.bis_message_download_enabled is True
    assert settings.bis_message_upload_uri is None


def test_segmented_event_handling_requires_an_explicit_group_list(monkeypatch) -> None:
    monkeypatch.setenv("SEGMENTED_EVENT_HANDLING", "true")
    monkeypatch.delenv("EVENT_HANDLING_GROUPS", raising=False)

    with pytest.raises(ValidationError, match="EVENT_HANDLING_GROUPS"):
        Settings(_env_file=None)


@pytest.mark.parametrize(
    ("value", "groups"), [('["users.profile"]', ["users.profile"]), ("[]", [])]
)
def test_event_handling_groups_are_loaded_as_json(monkeypatch, value, groups) -> None:
    monkeypatch.setenv("SEGMENTED_EVENT_HANDLING", "true")
    monkeypatch.setenv("EVENT_HANDLING_GROUPS", value)
    monkeypatch.setenv("USER_EVENTS_EXCHANGE", "users.events.test")

    settings = Settings(_env_file=None)

    assert settings.segmented_event_handling is True
    assert settings.event_handling_groups == groups
    assert settings.user_events_exchange == "users.events.test"


def test_session_revocation_can_be_configured_from_the_environment(monkeypatch) -> None:
    monkeypatch.setenv("SESSION_REVOKED_EXCHANGE", "auth.session.revoked.test")
    monkeypatch.setenv("SESSION_REVOCATION_FALLBACK_SECONDS", "60")

    settings = Settings(_env_file=None)

    assert settings.session_revoked_exchange == "auth.session.revoked.test"
    assert settings.session_revocation_fallback_seconds == 60.0


def test_session_revocation_fallback_must_be_positive() -> None:
    with pytest.raises(ValidationError, match="SESSION_REVOCATION_FALLBACK_SECONDS"):
        Settings(_env_file=None, session_revocation_fallback_seconds=0)


def test_revision_ttl_must_exceed_the_entry_retention() -> None:
    with pytest.raises(ValidationError, match="CHANNEL_ACCESS_CACHE_REVISION_TTL_SECONDS"):
        Settings(
            _env_file=None,
            channel_access_cache_ttl_seconds=30,
            channel_access_cache_stale_if_error_seconds=300,
            channel_access_cache_revision_ttl_seconds=330,
        )
