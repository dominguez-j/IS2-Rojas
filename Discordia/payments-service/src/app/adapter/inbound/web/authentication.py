"""Autenticación Bearer compartida por los endpoints REST."""

from fastapi import Request

from app.core.security import AccessTokenVerifier, InvalidTokenError

_BEARER_PREFIX = "Bearer "


def authenticated_username(request: Request, verifier: AccessTokenVerifier) -> str | None:
    """Extrae el username del Bearer token; el gateway ya lo validó, acá se revalida."""
    header = request.headers.get("authorization", "")
    if not header.startswith(_BEARER_PREFIX):
        return None
    token = header[len(_BEARER_PREFIX) :].strip()
    try:
        return verifier.verify(token)
    except InvalidTokenError:
        return None
