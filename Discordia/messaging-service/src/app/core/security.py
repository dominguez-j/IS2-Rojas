"""Validación del access token JWT compartido con el API Gateway."""

import re
from dataclasses import dataclass
from datetime import UTC, datetime
from typing import Protocol
from uuid import UUID

from jose import JWTError, jwt

_USERNAME_PATTERN = re.compile(r"^[a-z0-9._-]{3,22}$")
_ALGORITHMS = ("HS256",)


class InvalidTokenError(Exception):
    """El token no es válido, venció o no identifica a un usuario de Discordia."""


class SessionRevocationChecker(Protocol):
    async def is_revoked(self, session_id: UUID) -> bool: ...


@dataclass(frozen=True, slots=True)
class VerifiedToken:
    """Identidad y vigencia extraídas de un access token válido."""

    username: str
    expires_at: datetime
    session_id: UUID
    roles: tuple[str, ...] = ()


class AccessTokenVerifier:
    """Verifica firma, issuer y vigencia del token emitido por el Gateway.

    La identidad canónica es el subject, que coincide con el username de la cuenta.
    Nunca se confía en un identificador enviado por el cliente en un frame.
    """

    def __init__(
        self,
        secret: str,
        issuer: str,
        session_revocations: SessionRevocationChecker | None = None,
    ) -> None:
        if len(secret.encode("utf-8")) < 32:
            raise ValueError("JWT_SECRET debe tener al menos 32 bytes")
        self._secret = secret
        self._issuer = issuer
        self._session_revocations = session_revocations

    def verify(self, token: str) -> VerifiedToken:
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

        try:
            session_id = UUID(str(claims["sid"]))
        except (KeyError, TypeError, ValueError) as error:
            raise InvalidTokenError("El token no contiene una sesión válida") from error

        expires_at = datetime.fromtimestamp(int(claims["exp"]), tz=UTC)
        raw_roles = claims.get("roles", [])
        roles = (
            tuple(str(role).upper() for role in raw_roles) if isinstance(raw_roles, list) else ()
        )
        return VerifiedToken(
            username=username,
            expires_at=expires_at,
            session_id=session_id,
            roles=roles,
        )

    async def verify_active(self, token: str) -> VerifiedToken:
        verified = self.verify(token)
        await self.reject_if_revoked(verified)
        return verified

    async def reject_if_revoked(self, verified: VerifiedToken) -> None:
        if self._session_revocations is None:
            return
        try:
            revoked = await self._session_revocations.is_revoked(verified.session_id)
        except Exception as error:
            raise InvalidTokenError("No se pudo verificar la sesión") from error
        if revoked:
            raise InvalidTokenError("La sesión fue revocada")
