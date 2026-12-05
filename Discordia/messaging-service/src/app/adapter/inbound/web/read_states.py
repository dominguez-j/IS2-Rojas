"""Posiciones de lectura por canal, para los indicadores de no leídos del cliente."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Query, Request, Response
from fastapi.responses import JSONResponse

from app.application.errors import MessagingError
from app.application.port.inbound.channel_messaging import (
    MarkChannelReadCommand,
    MarkServerReadCommand,
)

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .frames import read_state_list_payload
from .problem_details import problem_response, status_for_code
from .schemas import (
    MALFORMED_BODY_RESPONSE,
    PROBLEM_RESPONSES,
    ReadStateList,
    ReadStateUpdate,
)


def read_states_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST de posiciones de lectura."""

    router = APIRouter()

    @router.get(
        "/api/v1/channels/read-states",
        summary="Listar las posiciones de lectura del usuario",
        description=(
            "Devuelve, para cada canal de texto que el usuario ve en todos sus servidores, el "
            "último mensaje de otro autor, el último leído y si tiene contenido sin leer."
        ),
        tags=["read-states"],
        response_model=ReadStateList,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 500)},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def list_read_states(request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            states = await dependencies.list_read_states.execute(username)
        except MessagingError as error:
            return _problem(request, error)
        return JSONResponse(status_code=200, content=read_state_list_payload(states))

    @router.put(
        "/api/v1/channels/read-states",
        summary="Marcar un servidor como leído",
        description=(
            "Avanza la posición de lectura hasta el último mensaje en cada canal de texto que el "
            "usuario ve en el servidor `serverId`. Un servidor ajeno o sin canales visibles no "
            "marca nada."
        ),
        tags=["read-states"],
        status_code=204,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 422, 500)},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def mark_server_read(
        request: Request, server_id: Annotated[UUID, Query(alias="serverId")]
    ) -> Response:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            await dependencies.mark_server_read.execute(
                MarkServerReadCommand(server_id=server_id, username=username)
            )
        except MessagingError as error:
            return _problem(request, error)
        return Response(status_code=204)

    @router.put(
        "/api/v1/channels/{channel_id}/read-state",
        summary="Marcar un canal como leído",
        description=(
            "Avanza la posición de lectura hasta `lastReadSeq`. Nunca retrocede y se acota al "
            "último mensaje del canal."
        ),
        tags=["read-states"],
        status_code=204,
        responses={**MALFORMED_BODY_RESPONSE, **PROBLEM_RESPONSES},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def mark_channel_read(
        channel_id: UUID, body: ReadStateUpdate, request: Request
    ) -> Response:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            await dependencies.mark_channel_read.execute(
                MarkChannelReadCommand(
                    channel_id=channel_id,
                    username=username,
                    last_read_seq=body.last_read_seq,
                )
            )
        except MessagingError as error:
            return _problem(request, error)
        return Response(status_code=204)

    return router


def _unauthorized(request: Request) -> JSONResponse:
    return problem_response(
        status=401,
        code="unauthorized",
        detail="Falta el access token o no es válido",
        instance=request.url.path,
    )


def _problem(request: Request, error: MessagingError) -> JSONResponse:
    return problem_response(
        status=status_for_code(error.code),
        code=error.code,
        detail=str(error),
        instance=request.url.path,
    )
