import pytest
from pydantic import ValidationError

from app.core.config import Settings


def test_settings_have_safe_local_defaults() -> None:
    settings = Settings(_env_file=None)

    assert settings.service_name == "notifications-service"
    assert settings.port == 8080
    assert settings.push_expo_enabled
    assert not settings.push_dm_simulation_enabled
    assert not settings.push_channel_simulation_enabled
    assert settings.rabbitmq_url.get_secret_value().startswith("amqp://")
    assert "guest:guest" not in str(settings.rabbitmq_url)


def test_push_consumers_are_explicit_and_independent_of_credentials() -> None:
    settings = Settings(
        _env_file=None, push_dm_simulation_enabled=True, push_channel_simulation_enabled=True
    )
    assert settings.push_dm_simulation_enabled
    assert settings.push_channel_simulation_enabled
    assert not hasattr(settings, "redis_url")
    assert not hasattr(settings, "jwt_secret")


def test_web_push_requires_a_private_vapid_key() -> None:
    with pytest.raises(ValidationError, match="WEB_PUSH_VAPID_PRIVATE_KEY"):
        Settings(_env_file=None, push_web_enabled=True)
    settings = Settings(
        _env_file=None,
        push_web_enabled=True,
        web_push_vapid_private_key="private-key",
        web_push_vapid_subject="mailto:ops@example.com",
    )
    assert settings.push_web_enabled
