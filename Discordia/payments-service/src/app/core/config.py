from pathlib import Path

from pydantic import SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Runtime configuration loaded from environment variables."""

    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
    )

    service_name: str = "payments-service"
    environment: str = "development"
    host: str = "0.0.0.0"
    port: int = 8080
    log_level: str = "INFO"
    database_url: SecretStr = SecretStr(
        "postgresql://discordia:discordia@localhost:5432/discordia_payments"
    )
    migration_path: Path = Path("migrations")
    discordia_jwt_secret: SecretStr = SecretStr("dev-discordia-jwt-secret-change-me-32bytes")
    jwt_issuer: str = "https://gateway.discordia.local"
    history_default_limit: int = 50
    history_max_limit: int = 100
    mercadopago_api_url: str = "https://api.mercadopago.com"
    mercadopago_access_token: SecretStr = SecretStr("")
    mercadopago_webhook_secret: SecretStr = SecretStr("")
    # URL pública del webhook (vía API Gateway); vacía en local, donde Mercado Pago no llega.
    mercadopago_notification_url: str = ""
    checkout_return_url: str = "http://localhost:8081/points"
    # Vuelta del checkout iniciado desde la app mobile: una página web que reabre la app. Vacía,
    # la app vuelve a `checkout_return_url`.
    checkout_app_return_url: str = ""
    payment_provider_timeout_seconds: float = 10.0


settings = Settings()
