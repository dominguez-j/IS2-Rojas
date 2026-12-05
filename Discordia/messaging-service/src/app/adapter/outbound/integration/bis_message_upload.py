from typing import Literal, Protocol
from uuid import UUID

import httpx
from pydantic import AwareDatetime, BaseModel, Field, ValidationError

from app.application.errors import (
    AttachmentUnavailableError,
    UploadReservationConflict,
    UploadReservationExpired,
    UploadReservationUnavailable,
)
from app.application.port.outbound.message_upload import (
    UploadDestination,
    UploadGrant,
    UploadStatus,
)

_GOOGLE_METADATA_IDENTITY = (
    "http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/identity"
)


class ServiceIdentityToken(Protocol):
    async def get(self) -> str: ...


class GoogleServiceIdentityToken:
    def __init__(self, client: httpx.AsyncClient, audience: str) -> None:
        self._client = client
        self._audience = audience

    async def get(self) -> str:
        response = await self._client.get(
            _GOOGLE_METADATA_IDENTITY,
            params={"audience": self._audience},
            headers={"Metadata-Flavor": "Google"},
            follow_redirects=False,
        )
        response.raise_for_status()
        return response.text.strip()


class _Grant(BaseModel):
    upload_id: UUID
    method: Literal["PUT"]
    url: str = Field(pattern=r"^https://")
    headers: dict[str, str]
    expires_at: AwareDatetime


class _Status(BaseModel):
    status: UploadStatus


class BisMessageUploadClient:
    def __init__(
        self, client: httpx.AsyncClient, base_url: str, token: ServiceIdentityToken
    ) -> None:
        self._client = client
        self._url = base_url.rstrip("/") + "/internal/v1/message-uploads"
        self._token = token

    async def reserve(
        self, actor: str, key: UUID, destination: UploadDestination, filename: str
    ) -> UploadGrant:
        target = (
            {"type": "DM", "conversation_id": str(destination.scope_id)}
            if destination.server_id is None
            else {
                "type": "CHANNEL",
                "channel_id": str(destination.scope_id),
                "server_id": str(destination.server_id),
            }
        )
        try:
            token = await self._token.get()
            response = await self._client.post(
                self._url,
                headers={"Authorization": f"Bearer {token}", "Idempotency-Key": str(key)},
                json={"actor_id": actor, "destination": target, "filename": filename},
                follow_redirects=False,
            )
            if response.status_code == 409:
                body = response.json()
                code = body.get("code") if isinstance(body, dict) else None
                if code == "UPLOAD_EXPIRED":
                    raise UploadReservationExpired("El intento de carga venció")
                if code == "IDEMPOTENCY_CONFLICT":
                    raise UploadReservationConflict("La solicitud ya corresponde a otro adjunto")
            response.raise_for_status()
            grant = _Grant.model_validate_json(response.content)
            return UploadGrant(grant.upload_id, grant.url, grant.headers, grant.expires_at)
        except (httpx.HTTPError, ValidationError, ValueError):
            raise UploadReservationUnavailable("No se pudo reservar la carga") from None

    async def status(self, actor: str, upload_id: UUID) -> UploadStatus:
        try:
            token = await self._token.get()
            response = await self._client.get(
                f"{self._url}/{upload_id}",
                headers={"Authorization": f"Bearer {token}", "X-Upload-Actor": actor},
                follow_redirects=False,
            )
            if response.status_code == 404:
                raise AttachmentUnavailableError("El adjunto no está disponible")
            response.raise_for_status()
            return _Status.model_validate_json(response.content).status
        except (httpx.HTTPError, ValidationError, ValueError):
            raise UploadReservationUnavailable("No se pudo consultar la carga") from None
