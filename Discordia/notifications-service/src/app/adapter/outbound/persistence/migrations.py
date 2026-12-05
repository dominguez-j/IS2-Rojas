from pathlib import Path

from sqlalchemy.ext.asyncio import AsyncEngine


async def run_migrations(engine: AsyncEngine, migration_directory: Path) -> None:
    async with engine.begin() as connection:
        # Concurrent Cloud Run revisions must finish migrations one at a time.
        await connection.exec_driver_sql("SELECT pg_advisory_xact_lock(18182, 1)")
        for migration in sorted(migration_directory.glob("*.sql")):
            script = migration.read_text(encoding="utf-8")
            for statement in split_sql_statements(script):
                await connection.exec_driver_sql(statement)


def split_sql_statements(script: str) -> list[str]:
    """Split a SQL script into statements that asyncpg can execute one by one."""
    statements: list[str] = []
    current: list[str] = []
    quote: str | None = None
    dollar_tag: str | None = None
    index = 0
    length = len(script)

    while index < length:
        char = script[index]

        if dollar_tag is not None:
            if script.startswith(dollar_tag, index):
                current.append(dollar_tag)
                index += len(dollar_tag)
                dollar_tag = None
            else:
                current.append(char)
                index += 1
            continue

        if quote is not None:
            current.append(char)
            if char == quote:
                if index + 1 < length and script[index + 1] == quote:
                    current.append(quote)
                    index += 2
                    continue
                quote = None
            index += 1
            continue

        if script.startswith("--", index):
            newline = script.find("\n", index)
            index = length if newline == -1 else newline
            continue

        if script.startswith("/*", index):
            closing = script.find("*/", index + 2)
            index = length if closing == -1 else closing + 2
            continue

        if char in {"'", '"'}:
            quote = char
            current.append(char)
            index += 1
            continue

        if char == "$":
            closing = script.find("$", index + 1)
            if closing != -1:
                name = script[index + 1 : closing]
                if name == "" or name.replace("_", "").isalnum():
                    dollar_tag = script[index : closing + 1]
                    current.append(dollar_tag)
                    index = closing + 1
                    continue

        if char == ";":
            statement = "".join(current).strip()
            if statement:
                statements.append(statement)
            current = []
            index += 1
            continue

        current.append(char)
        index += 1

    statement = "".join(current).strip()
    if statement:
        statements.append(statement)
    return statements
