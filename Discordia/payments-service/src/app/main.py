"""Application composition root."""

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import httpx
from fastapi import FastAPI
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncEngine, async_sessionmaker, create_async_engine

from app.adapter.inbound.web.dependencies import PaymentsDependencies
from app.adapter.inbound.web.health import health_router
from app.adapter.inbound.web.mercadopago_signature import MercadoPagoSignatureVerifier
from app.adapter.inbound.web.mercadopago_webhook import mercadopago_webhook_router
from app.adapter.inbound.web.openapi import (
    OPENAPI_DESCRIPTION,
    OPENAPI_TITLE,
    OPENAPI_VERSION,
    configure_openapi,
)
from app.adapter.inbound.web.points import points_router
from app.adapter.inbound.web.problem_details import register_problem_details
from app.adapter.inbound.web.purchases import purchases_router
from app.adapter.outbound.payment.mercadopago import MercadoPagoClient
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.points_repository import (
    SqlAlchemyPointPackageRepository,
    SqlAlchemyPointsLedgerRepository,
)
from app.adapter.outbound.persistence.purchase_repository import SqlAlchemyPurchaseRepository
from app.application.service.points import (
    GetPointsBalanceService,
    ListPointPackagesService,
    ListPointsHistoryService,
)
from app.application.service.purchases import (
    CreatePurchaseService,
    GetPurchaseService,
    ProcessPaymentNotificationService,
    RequestRefundService,
)
from app.core.config import settings
from app.core.database import async_database_url
from app.core.logging import configure_logging, get_logger
from app.core.security import AccessTokenVerifier

configure_logging(settings.log_level)
log = get_logger()

engine: AsyncEngine | None = None
http_client: httpx.AsyncClient | None = None
dependencies: PaymentsDependencies | None = None


async def database_ready() -> bool:
    """Return whether the service can reach its PostgreSQL database.

    A connection failure means "not ready" (503), not an unhandled error (500).
    """
    if engine is None:
        return False
    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
    except Exception:
        log.warning("database_unavailable", exc_info=True)
        return False
    return True


def get_dependencies() -> PaymentsDependencies:
    if dependencies is None:
        raise RuntimeError("Payments dependencies are not initialized")
    return dependencies


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncIterator[None]:
    """Prepare persistence and dependencies before serving and release them on shutdown."""
    global engine, http_client, dependencies
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    http_client = httpx.AsyncClient(timeout=settings.payment_provider_timeout_seconds)
    try:
        await run_migrations(engine, settings.migration_path)
        sessions = async_sessionmaker(engine, expire_on_commit=False)
        packages = SqlAlchemyPointPackageRepository(sessions)
        ledger = SqlAlchemyPointsLedgerRepository(sessions)
        purchases = SqlAlchemyPurchaseRepository(sessions)
        provider = MercadoPagoClient(
            http_client,
            api_url=settings.mercadopago_api_url,
            access_token=settings.mercadopago_access_token.get_secret_value(),
            notification_url=settings.mercadopago_notification_url,
            return_url=settings.checkout_return_url,
            app_return_url=settings.checkout_app_return_url,
        )
        dependencies = PaymentsDependencies(
            list_point_packages=ListPointPackagesService(packages),
            get_points_balance=GetPointsBalanceService(ledger),
            list_points_history=ListPointsHistoryService(
                ledger,
                default_limit=settings.history_default_limit,
                max_limit=settings.history_max_limit,
            ),
            create_purchase=CreatePurchaseService(packages, purchases, provider),
            get_purchase=GetPurchaseService(purchases),
            request_refund=RequestRefundService(purchases, provider),
            process_payment_notification=ProcessPaymentNotificationService(purchases, provider),
            token_verifier=AccessTokenVerifier(
                settings.discordia_jwt_secret.get_secret_value(),
                settings.jwt_issuer,
            ),
            webhook_signature_verifier=MercadoPagoSignatureVerifier(
                settings.mercadopago_webhook_secret.get_secret_value()
            ),
        )
    except Exception:
        await http_client.aclose()
        http_client = None
        await engine.dispose()
        engine = None
        raise

    log.info(
        "service_started",
        service=settings.service_name,
        environment=settings.environment,
    )
    try:
        yield
    finally:
        dependencies = None
        if http_client is not None:
            await http_client.aclose()
            http_client = None
        if engine is not None:
            await engine.dispose()
        engine = None
        log.info("service_stopped", service=settings.service_name)


app = FastAPI(
    title=OPENAPI_TITLE,
    version=OPENAPI_VERSION,
    description=OPENAPI_DESCRIPTION,
    lifespan=lifespan,
)
register_problem_details(app)
app.include_router(health_router(database_ready))
app.include_router(points_router(get_dependencies))
app.include_router(purchases_router(get_dependencies))
app.include_router(mercadopago_webhook_router(get_dependencies))
configure_openapi(app)
