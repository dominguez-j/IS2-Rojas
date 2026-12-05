"""Conversaciones directas: listado, historial y posición de lectura."""

from uuid import UUID

from fastapi import APIRouter, Query, Request, Response
from fastapi.responses import JSONResponse

from app.application.errors import MessagingError
from app.application.port.inbound.direct_messages import (
    ListDirectMessageHistoryCommand,
    MarkConversationReadCommand,
    SearchDirectMessagesCommand,
)

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .frames import history_page_payload, message_payload, message_search_payload
from .problem_details import problem_response, status_for_code
from .schemas import (
    MALFORMED_BODY_RESPONSE,
    PROBLEM_RESPONSES,
    DmConversationList,
    DmHistoryPage,
    MessageSearchPage,
    ReadStateUpdate,
)


def conversations_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST de mensajes directos."""

    router = APIRouter()

    @router.get(
        "/api/v1/conversations",
        summary="Listar las conversaciones directas",
        description=(
            "Devuelve las conversaciones del usuario con el último mensaje, la posición de "
            "lectura y la cantidad de mensajes sin leer."
        ),
        tags=["direct-messages"],
        response_model=DmConversationList,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 500)},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def list_conversations(request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            summaries = await dependencies.list_conversations.execute(username)
        except MessagingError as error:
            return _problem(request, error)
        return JSONResponse(
            status_code=200,
            content={
                "items": [
                    {
                        "id": str(summary.conversation.id),
                        "participantUsername": summary.other_username,
                        "lastMessage": (
                            message_payload(summary.last_message)
                            if summary.last_message is not None
                            else None
                        ),
                        "lastSeq": summary.last_seq,
                        "lastReadSeq": summary.last_read_seq,
                        "hasUnread": summary.has_unread,
                        "unreadCount": summary.unread_count,
                    }
                    for summary in summaries
                ]
            },
        )

    @router.get(
        "/api/v1/conversations/{conversation_id}/messages",
        summary="Listar el historial de una conversación directa",
        description=(
            "Devuelve los mensajes en orden cronológico ascendente por `seq`. `before` pagina "
            "hacia atrás y `after` hacia adelante; no se combinan."
        ),
        tags=["direct-messages"],
        response_model=DmHistoryPage,
        responses=PROBLEM_RESPONSES,
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def list_direct_messages(
        conversation_id: UUID,
        request: Request,
        before: int | None = Query(default=None),
        after: int | None = Query(default=None),
        limit: int | None = Query(default=None),
    ) -> JSONResponse:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            page = await dependencies.list_direct_message_history.execute(
                ListDirectMessageHistoryCommand(
                    conversation_id=conversation_id,
                    username=username,
                    before=before,
                    after=after,
                    limit=limit,
                )
            )
        except MessagingError as error:
            return _problem(request, error)
        return JSONResponse(status_code=200, content=history_page_payload(page))

    @router.get(
        "/api/v1/conversations/{conversation_id}/messages/search",
        summary="Buscar mensajes en una conversación directa",
        description=(
            "Devuelve los mensajes vigentes de la conversación, del más reciente al más viejo. "
            "`q` busca una subcadena sin distinguir mayúsculas y `author` filtra por username "
            "exacto; se puede usar uno o ambos. Solo el participante puede consultar."
        ),
        tags=["direct-messages"],
        response_model=MessageSearchPage,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 404, 422, 500)},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def search_direct_messages(
        conversation_id: UUID,
        request: Request,
        q: str | None = Query(default=None),
        author: str | None = Query(default=None),
        limit: int | None = Query(default=None),
        offset: int = Query(default=0, ge=0),
    ) -> JSONResponse:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            page = await dependencies.search_direct_messages.execute(
                SearchDirectMessagesCommand(
                    conversation_id=conversation_id,
                    username=username,
                    query=q,
                    author=author,
                    limit=limit,
                    offset=offset,
                )
            )
        except MessagingError as error:
            return _problem(request, error)
        return JSONResponse(status_code=200, content=message_search_payload(page))

    @router.put(
        "/api/v1/conversations/{conversation_id}/read-state",
        summary="Marcar una conversación directa como leída",
        description=(
            "Avanza la posición de lectura hasta `lastReadSeq`. Nunca retrocede y se acota al "
            "último mensaje de la conversación."
        ),
        tags=["direct-messages"],
        status_code=204,
        responses={**MALFORMED_BODY_RESPONSE, **PROBLEM_RESPONSES},
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def mark_conversation_read(
        conversation_id: UUID, body: ReadStateUpdate, request: Request
    ) -> Response:
        dependencies = get_dependencies()
        username = await authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return _unauthorized(request)
        try:
            await dependencies.mark_conversation_read.execute(
                MarkConversationReadCommand(
                    conversation_id=conversation_id,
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
