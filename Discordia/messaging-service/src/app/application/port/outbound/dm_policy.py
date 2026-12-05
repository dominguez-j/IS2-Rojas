from dataclasses import dataclass
from typing import Protocol


@dataclass(frozen=True, slots=True)
class DmPolicyResult:
    """Política de contacto resuelta por User Service."""

    recipient_exists: bool
    blocked: bool


class DmPolicyPort(Protocol):
    """Consulta si el destinatario existe y si hay un bloqueo en cualquier dirección."""

    async def check(self, sender_username: str, recipient_username: str) -> DmPolicyResult: ...
