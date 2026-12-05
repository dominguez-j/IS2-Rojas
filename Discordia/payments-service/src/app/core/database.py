"""Adapt libpq-style connection URLs to the asyncpg dialect of SQLAlchemy."""

from sqlalchemy.engine import URL, make_url

_LIBPQ_ONLY_QUERY_PARAMS = frozenset(
    {"channel_binding", "sslcert", "sslkey", "sslrootcert", "sslcrl"}
)


def async_database_url(raw: str) -> URL:
    """Translate sslmode and drop libpq-only parameters that asyncpg rejects."""
    url = make_url(raw).set(drivername="postgresql+asyncpg")
    raw_query = url.query
    query = {
        key: value
        for key, value in raw_query.items()
        if key not in _LIBPQ_ONLY_QUERY_PARAMS and key != "sslmode"
    }
    sslmode = raw_query.get("sslmode")
    if sslmode is not None:
        query["ssl"] = sslmode
    return url.set(query=query)
