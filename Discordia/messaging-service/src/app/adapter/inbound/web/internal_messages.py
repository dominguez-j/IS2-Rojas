"""Endpoint interno para borrar mensajes, consumido por Server Service al resolver reportes."""

from hmac import compare_digest
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException, Query, Response, status
from fastapi.responses import JSONResponse

from app.application.errors import (
    ChannelAccessDeniedError,
    MessageNotFoundError,
)
from app.application.port.inbound.channel_messaging import DeleteChannelMessageCommand
from app.core.config import settings

from .dependencies import DependenciesProvider


def _require_attachment_service_identity(authorization: str) -> None:
    secret = settings.internal_service_secret.get_secret_value()
    if not compare_digest(authorization.encode(), f"Internal {secret}".encode()):
        raise HTTPException(status_code=401, detail="Credencial interna inválida")


def internal_messages_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Router para endpoints internos de mensajes."""

    router = APIRouter()

    @router.get("/internal/message-attachments/{upload_id}/channel-link", include_in_schema=False)
    async def channel_attachment_link(
        upload_id: UUID,
        channel_id: Annotated[UUID, Query(alias="channelId")],
        authorization: str = Header(default=""),
    ) -> Response:
        _require_attachment_service_identity(authorization)
        links = get_dependencies().channel_attachment_links
        if links is None:
            return Response(status_code=503, headers={"Cache-Control": "no-store"})
        active = await links.has_active_channel_attachment(upload_id, channel_id)
        return Response(status_code=204 if active else 404, headers={"Cache-Control": "no-store"})

    @router.get(
        "/internal/message-attachments/{upload_id}/dm-authorization", include_in_schema=False
    )
    async def direct_attachment_authorization(
        upload_id: UUID,
        conversation_id: Annotated[UUID, Query(alias="conversationId")],
        username: Annotated[str, Query(pattern=r"^[a-z0-9._-]{3,22}$")],
        authorization: str = Header(default=""),
    ) -> Response:
        _require_attachment_service_identity(authorization)
        headers = {"Cache-Control": "no-store"}
        access = get_dependencies().direct_attachment_access
        if access is None:
            return Response(status_code=503, headers=headers)
        message_id = await access.find_readable_attachment_message(
            upload_id, conversation_id, username
        )
        if message_id is None:
            return Response(status_code=404, headers=headers)
        return JSONResponse({"message_id": str(message_id)}, headers=headers)

    @router.post(
        "/internal/messages/{message_id}/delete",
        include_in_schema=False,
        summary="Eliminar un mensaje (consulta interna de Server Service)",
        description=(
            "Borra lógicamente un mensaje de canal. Requiere credencial interna. "
            "El usuario debe tener permiso manage_messages o ser el autor del mensaje."
        ),
        tags=["internal"],
        responses={
            200: {"description": "Mensaje eliminado lógicamente"},
            401: {"description": "Credencial interna inválida"},
            403: {"description": "No tiene permiso para eliminar este mensaje"},
            404: {"description": "Mensaje no encontrado"},
        },
    )
    async def delete_message_internal(
        message_id: UUID,
        requester_username: str,
        internal_secret: str = Header(..., alias="Authorization"),
    ) -> dict[str, object]:
        # Extraer el token de "Internal <secret>"
        if not internal_secret.startswith("Internal "):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Credencial interna inválida",
            )
        secret = internal_secret[9:]  # "Internal " = 9 chars

        # Verificar credencial
        if secret != settings.internal_service_secret.get_secret_value():
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Credencial interna inválida",
            )

        deps = get_dependencies()

        try:
            message = await deps.delete_channel_message.execute(
                DeleteChannelMessageCommand(
                    message_id=message_id,
                    username=requester_username,
                )
            )
        except MessageNotFoundError as e:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail=str(e),
            ) from e
        except ChannelAccessDeniedError as e:
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=str(e),
            ) from e
        except Exception as e:
            raise HTTPException(
                status_code=status.HTTP_500_INTERNAL_SERVER_ERROR,
                detail=f"Error interno: {str(e)}",
            ) from e

        return {
            "status": "deleted",
            "messageId": str(message.id),
            "deletedAt": message.deleted_at.isoformat() if message.deleted_at else None,
            "deletedBy": message.deleted_by,
        }

    return router
