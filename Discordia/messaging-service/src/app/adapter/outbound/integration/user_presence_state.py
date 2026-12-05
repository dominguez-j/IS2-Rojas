"""Cliente del estado elegido del perfil en User Service."""

from typing import cast
from urllib.parse import quote

import httpx

from app.application.model.presence import CHOSEN_STATES, ChosenState


class UserServicePresenceStateClient:
    """Consulta el estado elegido de un usuario del que todavía no llegó ningún evento."""

    def __init__(self, client: httpx.AsyncClient, *, base_url: str, internal_secret: str) -> None:
        self._client = client
        self._base_url = base_url.rstrip("/")
        self._internal_secret = internal_secret

    async def fetch(self, username: str) -> ChosenState | None:
        response = await self._client.get(
            f"{self._base_url}/internal/users/{quote(username, safe='')}/presence-state",
            headers={"Authorization": f"Internal {self._internal_secret}"},
        )
        if response.status_code == 404:
            return None
        response.raise_for_status()
        payload = response.json()
        state = payload.get("state") if isinstance(payload, dict) else None
        if state not in CHOSEN_STATES:
            raise ValueError("User Service devolvió un estado desconocido")
        return cast(ChosenState, state)
