from app.core.database import async_database_url


def test_async_database_url_translates_sslmode_for_asyncpg() -> None:
    url = async_database_url(
        "postgresql://user:secret@ep.example.neon.tech/db?sslmode=require&channel_binding=require"
    )
    assert url.drivername == "postgresql+asyncpg"
    assert url.query.get("ssl") == "require"
    assert "sslmode" not in url.query
    assert "channel_binding" not in url.query


def test_async_database_url_drops_libpq_only_query_parameters() -> None:
    url = async_database_url(
        "postgresql://user:secret@ep.example.neon.tech/db"
        "?sslmode=require&sslcert=/certs/client.crt&sslkey=/certs/client.key"
        "&sslrootcert=/certs/root.crt"
    )
    assert url.query.get("ssl") == "require"
    assert not {"sslcert", "sslkey", "sslrootcert"} & set(url.query)


def test_async_database_url_preserves_other_query_parameters() -> None:
    url = async_database_url(
        "postgresql://user:secret@localhost:5432/db?application_name=messaging"
    )
    assert url.drivername == "postgresql+asyncpg"
    assert url.query.get("application_name") == "messaging"
    assert "ssl" not in url.query
