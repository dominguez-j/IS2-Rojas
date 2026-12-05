"""Validaciones compartidas por las búsquedas de mensajes."""

from app.application.errors import InvalidSearchQueryError

MAX_QUERY_LENGTH = 200
MAX_AUTHOR_LENGTH = 22


def validated_query(value: str | None) -> str | None:
    query = value.strip() if value is not None else ""
    if not query:
        return None
    if len(query) > MAX_QUERY_LENGTH:
        raise InvalidSearchQueryError(
            f"El texto de búsqueda no puede superar los {MAX_QUERY_LENGTH} caracteres"
        )
    return query


def validated_author(value: str | None) -> str | None:
    author = value.strip() if value is not None else ""
    if author.startswith("@"):
        author = author[1:]
    if not author:
        return None
    if len(author) > MAX_AUTHOR_LENGTH:
        raise InvalidSearchQueryError(
            f"El autor no puede superar los {MAX_AUTHOR_LENGTH} caracteres"
        )
    if any(character.isspace() for character in author):
        raise InvalidSearchQueryError("El autor debe ser un username sin espacios")
    return author


def validated_limit(value: int | None, *, default: int, maximum: int) -> int:
    limit = default if value is None else value
    if limit < 1 or limit > maximum:
        raise InvalidSearchQueryError(f"El límite debe estar entre 1 y {maximum}")
    return limit


def validated_offset(value: int) -> int:
    if value < 0:
        raise InvalidSearchQueryError("El offset debe ser mayor o igual a 0")
    return value
