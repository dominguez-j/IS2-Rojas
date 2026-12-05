from app.core.config import Settings

_ENV_KEYS = (
    "SERVICE_NAME",
    "ENVIRONMENT",
    "HOST",
    "PORT",
    "LOG_LEVEL",
    "DATABASE_URL",
    "DISCORDIA_JWT_SECRET",
    "JWT_ISSUER",
)


def test_settings_defaults(monkeypatch) -> None:
    for key in _ENV_KEYS:
        monkeypatch.delenv(key, raising=False)

    settings = Settings(_env_file=None)

    assert settings.service_name == "payments-service"
    assert settings.port == 8080
    assert settings.migration_path.name == "migrations"
    assert settings.database_url.get_secret_value().endswith("/discordia_payments")
    assert settings.jwt_issuer == "https://gateway.discordia.local"
    assert settings.history_default_limit <= settings.history_max_limit


def test_database_url_comes_from_the_environment(monkeypatch) -> None:
    monkeypatch.setenv("DATABASE_URL", "postgresql://user:secret@db:5432/payments")

    settings = Settings(_env_file=None)

    assert settings.database_url.get_secret_value() == "postgresql://user:secret@db:5432/payments"
