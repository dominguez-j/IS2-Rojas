from datetime import UTC, datetime, timedelta
from pathlib import Path
from shutil import copyfile
from uuid import uuid4

import pytest
from sqlalchemy import text

from app.adapter.outbound.persistence.migrations import (
    run_migrations,
    split_sql_statements,
)


class _FakeConnection:
    def __init__(self) -> None:
        self.statements: list[str] = []

    async def exec_driver_sql(self, statement: str) -> None:
        self.statements.append(statement)


class _FakeTransaction:
    def __init__(self, connection: _FakeConnection) -> None:
        self._connection = connection

    async def __aenter__(self) -> _FakeConnection:
        return self._connection

    async def __aexit__(self, *_args: object) -> bool:
        return False


class _FakeEngine:
    def __init__(self) -> None:
        self.connection = _FakeConnection()

    def begin(self) -> _FakeTransaction:
        return _FakeTransaction(self.connection)


def test_split_sql_statements_splits_on_semicolons() -> None:
    script = "ALTER TABLE a ADD COLUMN x int;\nALTER TABLE a ADD COLUMN y int;"
    assert split_sql_statements(script) == [
        "ALTER TABLE a ADD COLUMN x int",
        "ALTER TABLE a ADD COLUMN y int",
    ]


def test_split_sql_statements_ignores_semicolons_in_string_literals() -> None:
    script = "INSERT INTO t (v) VALUES ('a;b');"
    assert split_sql_statements(script) == ["INSERT INTO t (v) VALUES ('a;b')"]


def test_split_sql_statements_ignores_semicolons_in_dollar_quoted_bodies() -> None:
    script = "CREATE FUNCTION f() RETURNS int AS $$ BEGIN; RETURN 1; END; $$ LANGUAGE plpgsql;"
    assert split_sql_statements(script) == [
        "CREATE FUNCTION f() RETURNS int AS $$ BEGIN; RETURN 1; END; $$ LANGUAGE plpgsql"
    ]


def test_split_sql_statements_skips_comments_and_blank_input() -> None:
    assert split_sql_statements("-- only a comment\n") == []
    assert split_sql_statements("/* block */ SELECT 1;;") == ["SELECT 1"]


@pytest.mark.asyncio
async def test_run_migrations_executes_each_statement(tmp_path) -> None:
    (tmp_path / "001_multi.sql").write_text(
        "CREATE TABLE a (id int);\nALTER TABLE a ADD COLUMN c int;",
        encoding="utf-8",
    )
    engine = _FakeEngine()

    await run_migrations(engine, tmp_path)

    lock, *statements = engine.connection.statements
    assert lock.startswith("SELECT pg_advisory_xact_lock(")
    assert statements == [
        "CREATE TABLE a (id int)",
        "ALTER TABLE a ADD COLUMN c int",
    ]


@pytest.mark.asyncio
async def test_multicuenta_backfill_preserves_legacy_rows_and_reports_endpoint_conflicts(
    postgres_engine, tmp_path
) -> None:
    migrations = Path("migrations")
    for legacy in migrations.glob("*.sql"):
        if legacy.name < "019_push_multicuenta.sql":
            copyfile(legacy, tmp_path / legacy.name)
    await run_migrations(postgres_engine, tmp_path)

    now = datetime.now(UTC)
    rows = [
        dict(
            env=env,
            id=uuid4(),
            user=user,
            sid=uuid4(),
            version=uuid4(),
            paused=paused,
            expires=now + timedelta(days=days),
            token=token,
            platform="web" if token and token.startswith("{") else "android",
            provider="webpush" if token and token.startswith("{") else "expo",
        )
        for env, user, paused, days, token in [
            ("test", "active", False, 3, "ExpoPushToken[active]"),
            ("test", "paused", True, 3, "ExpoPushToken[paused]"),
            ("test", "expired", False, -2, "ExpoPushToken[expired]"),
            ("test", "revoked", True, -1, None),
            ("test", "first", False, 2, '{"endpoint":"https://push.example/shared"}'),
            ("test", "second", False, 2, '{"endpoint": "https://push.example/shared"}'),
            ("other", "first", False, 2, '{"endpoint":"https://push.example/shared"}'),
            ("test", "invalid", False, -1, r'{"endpoint":"https://push.example/\u0000"}'),
        ]
    ]
    async with postgres_engine.begin() as connection:
        await connection.execute(
            text("""
            INSERT INTO push_installations (
                environment, installation_id, username, session_id, registration_version, paused,
                expires_at, updated_at, push_token, platform, provider
            ) VALUES (:env, :id, :user, :sid, :version, :paused, :expires, :now, :token,
                      :platform, :provider)
            """),
            [{**row, "now": now} for row in rows],
        )
        await connection.execute(
            text("INSERT INTO push_session_revocations VALUES ('test', :sid, :now)"),
            {"sid": rows[3]["sid"], "now": now},
        )

    generations = None
    for _ in range(2):
        await run_migrations(postgres_engine, migrations)
        await postgres_engine.dispose()
        async with postgres_engine.connect() as connection:
            copies = (
                await connection.execute(
                    text("""
                SELECT d.environment, d.destination_id, d.legacy_installation_id, a.username,
                       a.session_id, a.registration_version, a.paused, a.expires_at, d.push_token
                FROM push_destinations d JOIN push_installation_accounts a
                USING (environment, destination_id)
                """)
                )
            ).all()
            assert set(copies) == {
                (
                    r["env"],
                    r["id"],
                    r["id"],
                    r["user"],
                    r["sid"],
                    r["version"],
                    r["paused"],
                    r["expires"],
                    r["token"],
                )
                for r in rows
            }
            conflicts = (
                await connection.execute(
                    text("""
                SELECT environment, installation_id, reason FROM push_legacy_destination_conflicts
                """)
                )
            ).all()
            assert set(conflicts) == {
                ("test", rows[4]["id"], "duplicate_provider_identity"),
                ("test", rows[5]["id"], "duplicate_provider_identity"),
                ("test", rows[7]["id"], "invalid_provider_identity"),
            }
            current_generations = set(
                await connection.execute(
                    text("""
                SELECT environment, destination_id, generation FROM push_destinations
                """)
                )
            )
            if generations is not None:
                assert current_generations == generations
            generations = current_generations
            assert (
                await connection.scalar(
                    text("""
                SELECT count(*) FROM push_delivery_installations
                WHERE push_token IS NOT NULL AND NOT paused AND expires_at > now()
                """)
                )
                == 4
            )

    async with postgres_engine.begin() as connection:
        await connection.execute(
            text(
                "DELETE FROM push_installations WHERE environment = :env AND installation_id = :id"
            ),
            {"env": "test", "id": rows[5]["id"]},
        )
        await connection.execute(text("SELECT push_backfill_legacy_installations('test')"))
        assert (
            await connection.scalar(text("SELECT count(*) FROM push_legacy_destination_conflicts"))
            == 1
        )
        assert (
            await connection.scalar(
                text("SELECT provider_identity FROM push_destinations WHERE destination_id = :id"),
                {"id": rows[4]["id"]},
            )
            == "https://push.example/shared"
        )
        assert (
            await connection.scalar(
                text("SELECT COUNT(*) FROM push_installation_accounts WHERE destination_id = :id"),
                {"id": rows[5]["id"]},
            )
            == 0
        )
