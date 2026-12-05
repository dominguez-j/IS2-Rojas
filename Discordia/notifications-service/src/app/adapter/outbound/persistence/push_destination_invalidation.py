from datetime import datetime
from uuid import UUID

from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession

from app.application.port.outbound.push_installation_repository import PushProvider


async def invalidate_push_generation(
    session: AsyncSession,
    environment: str,
    destination_id: UUID,
    generation: UUID,
    provider: PushProvider,
    now: datetime,
    *,
    token: str | None = None,
) -> bool:
    updated = await session.scalar(
        text("""
            WITH multicuenta AS (
                SELECT 1 FROM push_multicuenta_environments WHERE environment = :env
            ), legacy AS (
                UPDATE push_installations
                SET push_token = NULL, registration_version = gen_random_uuid(),
                    updated_at = :now
                WHERE environment = :env AND installation_id = :id
                  AND registration_version = :version AND provider = :provider
                  AND push_token IS NOT NULL
                  AND (CAST(:token AS TEXT) IS NULL OR push_token = :token)
                  AND NOT EXISTS (SELECT 1 FROM multicuenta)
                RETURNING 1
            ), destination AS (
                UPDATE push_destinations
                SET push_token = NULL, provider_identity = NULL,
                    generation = gen_random_uuid(), updated_at = :now
                WHERE environment = :env AND destination_id = :id
                  AND generation = :version AND provider = :provider
                  AND push_token IS NOT NULL
                  AND (CAST(:token AS TEXT) IS NULL OR push_token = :token)
                  AND EXISTS (SELECT 1 FROM multicuenta)
                RETURNING 1
            )
            SELECT EXISTS (SELECT 1 FROM legacy UNION ALL SELECT 1 FROM destination)
            """),
        {
            "env": environment,
            "id": destination_id,
            "version": generation,
            "provider": provider,
            "token": token,
            "now": now,
        },
    )
    return bool(updated)
