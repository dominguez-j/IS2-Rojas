"""Cliente de la política de contacto de User Service para DMs y llamadas."""

import httpx

from app.application.errors import DmPolicyUnavailableError
from app.application.port.outbound.dm_policy import DmPolicyResult
from app.core.logging import get_logger

log = get_logger()


class UserServiceDmPolicyClient:
    """Consulta si el destinatario existe y si alguna de las partes bloqueó a la otra."""

    def __init__(self, client: httpx.AsyncClient, *, base_url: str, internal_secret: str) -> None:
        self._client = client
        self._base_url = base_url.rstrip("/")
        self._internal_secret = internal_secret

    async def check(self, sender_username: str, recipient_username: str) -> DmPolicyResult:
        url = f"{self._base_url}/internal/users/dm-policy"
        try:
            response = await self._client.get(
                url,
                params={"sender": sender_username, "recipient": recipient_username},
                headers=self._headers(),
            )
        except httpx.HTTPError as error:
            raise DmPolicyUnavailableError(
                "No se pudo consultar la política de mensajes directos"
            ) from error

        if response.status_code == 401:
            log.error(
                "dm_policy_rejected",
                detail="User Service rechazó la credencial interna",
            )
            raise DmPolicyUnavailableError(
                "La credencial interna para consultar bloqueos fue rechazada"
            )
        if response.status_code != 200:
            raise DmPolicyUnavailableError(
                f"User Service respondió {response.status_code} al consultar la política"
            )

        try:
            payload = response.json()
        except ValueError as error:
            raise DmPolicyUnavailableError(
                "User Service devolvió una respuesta inválida al consultar la política"
            ) from error
        if not isinstance(payload, dict):
            raise DmPolicyUnavailableError(
                "User Service devolvió una respuesta inválida al consultar la política"
            )
        recipient_exists = payload.get("recipientExists")
        blocked = payload.get("blocked")
        if not isinstance(recipient_exists, bool) or not isinstance(blocked, bool):
            raise DmPolicyUnavailableError(
                "User Service devolvió una respuesta inválida al consultar la política"
            )
        return DmPolicyResult(recipient_exists=recipient_exists, blocked=blocked)

    def _headers(self) -> dict[str, str]:
        return {"Authorization": f"Internal {self._internal_secret}"}
