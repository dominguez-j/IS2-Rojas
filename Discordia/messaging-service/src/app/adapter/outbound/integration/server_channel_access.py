"""Cliente de la API interna de autorización de Server Service."""

from urllib.parse import quote
from uuid import UUID

import httpx

from app.application.errors import (
    ChannelAccessUnavailableError,
    ChannelNotFoundError,
    MentionDirectoryUnavailableError,
    ServerWatchDeniedError,
    ServerWatchNotFoundError,
    ServerWatchUnavailableError,
)
from app.application.model.channel_access import ChannelAccess
from app.application.model.mentions import MentionDirectory
from app.application.model.read_state import VisibleChannel
from app.core.logging import get_logger

log = get_logger()


class ServerChannelAccessClient:
    """Consulta permisos efectivos sobre un canal en el servicio dueño del dominio."""

    def __init__(self, client: httpx.AsyncClient, *, base_url: str, internal_secret: str) -> None:
        self._client = client
        self._base_url = base_url.rstrip("/")
        self._internal_secret = internal_secret

    async def authorize(self, channel_id: UUID, username: str) -> ChannelAccess:
        url = f"{self._base_url}/internal/servers/channels/{channel_id}/authorization"
        try:
            response = await self._client.get(
                url, params={"username": username}, headers=self._headers()
            )
        except httpx.HTTPError as error:
            raise ChannelAccessUnavailableError(
                "No se pudo consultar la autorización del canal"
            ) from error

        if response.status_code == 404:
            raise ChannelNotFoundError("El canal no existe")
        if response.status_code == 401:
            log.error(
                "channel_authorization_rejected",
                detail="Server Service rechazó la credencial interna",
            )
            raise ChannelAccessUnavailableError(
                "La credencial interna para autorizar canales fue rechazada"
            )
        if response.status_code != 200:
            raise ChannelAccessUnavailableError(
                f"Server Service respondió {response.status_code} al autorizar el canal"
            )

        payload = response.json()
        return ChannelAccess(
            channel_id=UUID(payload["channelId"]),
            server_id=UUID(payload["serverId"]),
            type=str(payload["type"]),
            permissions=frozenset(payload.get("permissions", [])),
            blocked_words=frozenset(payload.get("blockedWords", [])),
        )

    async def list_visible_channels(self, username: str) -> list[VisibleChannel]:
        url = f"{self._base_url}/internal/servers/users/{quote(username, safe='')}/channels"
        try:
            response = await self._client.get(url, headers=self._headers())
        except httpx.HTTPError as error:
            raise ChannelAccessUnavailableError(
                "No se pudieron consultar los canales visibles"
            ) from error

        if response.status_code == 401:
            log.error(
                "visible_channels_rejected",
                detail="Server Service rechazó la credencial interna",
            )
            raise ChannelAccessUnavailableError(
                "La credencial interna para listar canales fue rechazada"
            )
        if response.status_code != 200:
            raise ChannelAccessUnavailableError(
                f"Server Service respondió {response.status_code} al listar canales visibles"
            )

        return [
            VisibleChannel(
                channel_id=UUID(item["channelId"]),
                server_id=UUID(item["serverId"]),
            )
            for item in response.json()
        ]

    async def mention_targets(self, channel_id: UUID, username: str) -> MentionDirectory:
        """Directorio de menciones del canal: miembros visibles, roles y permiso de @everyone."""
        url = f"{self._base_url}/internal/servers/channels/{channel_id}/mention-targets"
        try:
            response = await self._client.get(
                url, params={"username": username}, headers=self._headers()
            )
        except httpx.HTTPError as error:
            raise MentionDirectoryUnavailableError(
                "No se pudo consultar el directorio de menciones"
            ) from error

        if response.status_code == 401:
            log.error(
                "mention_targets_rejected",
                detail="Server Service rechazó la credencial interna",
            )
            raise MentionDirectoryUnavailableError(
                "La credencial interna para resolver menciones fue rechazada"
            )
        if response.status_code != 200:
            raise MentionDirectoryUnavailableError(
                f"Server Service respondió {response.status_code} al resolver menciones"
            )

        payload = response.json()
        return MentionDirectory(
            members={
                str(member["username"]).strip().lower(): tuple(
                    str(role) for role in member.get("roles", [])
                )
                for member in payload.get("members", [])
            },
            roles=tuple(str(role) for role in payload.get("roles", [])),
            can_mention_everyone=bool(payload.get("canMentionEveryone", False)),
        )

    async def authorize_server_watch(self, server_id: UUID, username: str) -> None:
        url = f"{self._base_url}/internal/servers/{server_id}/watch-authorization"
        try:
            response = await self._client.get(
                url, params={"username": username}, headers=self._headers()
            )
        except httpx.HTTPError as error:
            raise ServerWatchUnavailableError(
                "No se pudo consultar la autorización del servidor"
            ) from error
        if response.status_code == 403:
            raise ServerWatchDeniedError("El usuario no puede observar ese servidor")
        if response.status_code == 404:
            raise ServerWatchNotFoundError("El servidor no existe")
        if response.status_code != 204:
            raise ServerWatchUnavailableError(
                f"Server Service respondió {response.status_code} al autorizar el servidor"
            )

    def _headers(self) -> dict[str, str]:
        return {"Authorization": f"Internal {self._internal_secret}"}
