import pytest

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

    assert engine.connection.statements == [
        "CREATE TABLE a (id int)",
        "ALTER TABLE a ADD COLUMN c int",
    ]
