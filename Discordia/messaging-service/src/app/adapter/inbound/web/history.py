"""Historial REST de canales: paginación por cursor y errores Problem Details (RFC 9457)."""

from uuid import UUID

from fastapi import APIRouter, Query, Request
from fastapi.responses import JSONResponse

from app.application.errors import MessagingError
from app.application.port.inbound.channel_messaging import ListChannelHistoryCommand

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .frames import history_page_payload
from .problem_details import problem_response, status_for_code
from .schemas import PROBLEM_RESPONSES, HistoryPage


def history_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST del historial de canales."""

    router = APIRouter()

    @router.get(
        "/api/v1/channels/{channel_id}/messages",
        summary="Listar el historial de un canal",
        description=(
            "Devuelve los mensajes del canal en orden cronológico ascendente por `seq`. "
            "`before` pagina hacia atrás y `after` hacia adelante; no se combinan."
        ),
        tags=["messages"],
        response_model=HistoryPage,
        responses=PROBLEM_RESPONSES,
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def list_channel_messages(
        channel_id: UUID,
        request: Request,
        before: int | None = Query(default=None),
        after: int | None = Query(default=None),
        limit: int | None = Query(default=None),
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
            page = await dependencies.list_channel_history.execute(
                ListChannelHistoryCommand(
                    channel_id=channel_id,
                    username=username,
                    before=before,
                    after=after,
                    limit=limit,
                )
            )
        except MessagingError as error:
            return problem_response(
                status=status_for_code(error.code),
                code=error.code,
                detail=str(error),
                instance=request.url.path,
            )
        return JSONResponse(status_code=200, content=history_page_payload(page))

    return router
