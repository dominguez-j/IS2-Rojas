"""Búsqueda REST de mensajes dentro de los canales visibles de un servidor."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Query, Request
from fastapi.responses import JSONResponse

from app.application.errors import MessagingError
from app.application.port.inbound.channel_messaging import SearchChannelMessagesCommand

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .frames import message_search_payload
from .problem_details import problem_response, status_for_code
from .schemas import PROBLEM_RESPONSES, MessageSearchPage


def search_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST de búsqueda de mensajes."""

    router = APIRouter()

    @router.get(
        "/api/v1/channels/search",
        summary="Buscar mensajes en un servidor",
        description=(
            "Devuelve los mensajes vigentes de los canales de texto que el usuario ve en el "
            "servidor `serverId`, del más reciente al más viejo. `q` busca una subcadena sin "
            "distinguir mayúsculas y `author` filtra por username exacto; se puede usar uno o "
            "ambos."
        ),
        tags=["messages"],
        response_model=MessageSearchPage,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 422, 500)},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def search_channel_messages(
        request: Request,
        server_id: Annotated[UUID, Query(alias="serverId")],
        q: str | None = Query(default=None),
        author: str | None = Query(default=None),
        limit: int | None = Query(default=None),
        offset: int = Query(default=0, ge=0),
    ) -> JSONResponse:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return problem_response(
                status=401,
                code="unauthorized",
                detail="Falta el access token o no es válido",
                instance=request.url.path,
            )
        try:
            page = await dependencies.search_channel_messages.execute(
                SearchChannelMessagesCommand(
                    server_id=server_id,
                    username=username,
                    query=q,
                    author=author,
                    limit=limit,
                    offset=offset,
                )
            )
        except MessagingError as error:
            return problem_response(
                status=status_for_code(error.code),
                code=error.code,
                detail=str(error),
                instance=request.url.path,
            )
        return JSONResponse(status_code=200, content=message_search_payload(page))

    return router
