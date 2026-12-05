"""Validación del access token JWT compartido con el API Gateway."""

import re

from jose import JWTError, jwt

_USERNAME_PATTERN = re.compile(r"^[a-z0-9._-]{3,22}$")
_ALGORITHMS = ("HS256",)


class InvalidTokenError(Exception):
    """El token no es válido, venció o no identifica a un usuario de Discordia."""


class AccessTokenVerifier:
    """Verifica firma, issuer y vigencia del token emitido por el Gateway.

    El Gateway ya validó el token y descartó las sesiones revocadas; acá se revalida para no
    confiar en la red interna. La identidad es el subject, que coincide con el username: el
    saldo de un usuario nunca se resuelve con un identificador enviado por el cliente.
    """

    def __init__(self, secret: str, issuer: str) -> None:
        if len(secret.encode("utf-8")) < 32:
            raise ValueError("JWT_SECRET debe tener al menos 32 bytes")
        self._secret = secret
        self._issuer = issuer

    def verify(self, token: str) -> str:
        """Devuelve el username canónico del token."""
        try:
            claims = jwt.decode(
                token,
                self._secret,
                algorithms=list(_ALGORITHMS),
                issuer=self._issuer,
                options={"require_exp": True, "verify_aud": False},
            )
        except JWTError as error:
            raise InvalidTokenError("Token inválido o vencido") from error

        username = str(claims.get("sub", "")).strip().lower()
        if not _USERNAME_PATTERN.fullmatch(username):
            raise InvalidTokenError("El token no identifica a un usuario válido")
        return username
