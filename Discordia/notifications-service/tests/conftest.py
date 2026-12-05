import os
from base64 import urlsafe_b64encode
from pathlib import Path
from uuid import uuid4

import pytest
from cryptography.hazmat.primitives.asymmetric import ec
from sqlalchemy import text
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

from app.adapter.outbound.persistence.migrations import run_migrations
from app.core.logging import configure_logging


@pytest.fixture
def vapid_raw_key() -> str:
    key = ec.generate_private_key(ec.SECP256R1())
    scalar = key.private_numbers().private_value.to_bytes(32, "big")
    return urlsafe_b64encode(scalar).decode().rstrip("=")


@pytest.fixture
async def postgres_engine():
    configure_logging("INFO")
    url = os.environ.get("NS_TEST_POSTGRES_URL")
    if not url:
        pytest.skip("NS_TEST_POSTGRES_URL is required for the PostgreSQL integration test")
    schema = f"ns_test_{uuid4().hex}"
    admin = create_async_engine(url)
    engine = create_async_engine(url, connect_args={"server_settings": {"search_path": schema}})
    async with admin.begin() as connection:
        await connection.execute(text(f"CREATE SCHEMA {schema}"))
    try:
        yield engine
    finally:
        await engine.dispose()
        async with admin.begin() as connection:
            await connection.execute(text(f"DROP SCHEMA {schema} CASCADE"))
        await admin.dispose()


@pytest.fixture
async def postgres_sessions(postgres_engine):
    await run_migrations(postgres_engine, Path("migrations"))
    return async_sessionmaker(postgres_engine)
