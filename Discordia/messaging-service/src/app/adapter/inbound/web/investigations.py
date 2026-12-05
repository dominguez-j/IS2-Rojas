import re
from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Query, Request

from app.adapter.inbound.web.dependencies import DependenciesProvider
from app.adapter.inbound.web.problem_details import problem_response
from app.adapter.inbound.web.schemas import (
    PROBLEM_RESPONSES,
    InvestigationActivityItem,
    InvestigationActivityResponse,
)
from app.core.security import InvalidTokenError

_USERNAME_PATTERN = re.compile(r"^[a-z0-9._-]{3,22}$")


def investigations_router(get_dependencies: DependenciesProvider) -> APIRouter:
    router = APIRouter()

    @router.get(
        "/api/v1/admin/messages/activity",
        summary="Consultar actividad reciente para un expediente",
        description=(
            "Resume mensajes vigentes de canales por autor o por canales. "
            "No expone contenido ni mensajes directos y requiere rol STAFF."
        ),
        tags=["administration"],
        response_model=InvestigationActivityResponse,
        responses=PROBLEM_RESPONSES,
        openapi_extra={"security": [{"bearerAuth": []}]},
    )
    async def activity(
        request: Request,
        username: str | None = Query(default=None),
        channel_id: Annotated[list[UUID] | None, Query(alias="channelId")] = None,
    ) -> InvestigationActivityResponse:
        dependencies = get_dependencies()
        header = request.headers.get("authorization", "")
        if not header.startswith("Bearer "):
            return problem_response(
                status=401,
                code="unauthorized",
                detail="Falta el access token o no es válido",
                instance=request.url.path,
            )
        try:
            token = await dependencies.token_verifier.verify_active(header[7:].strip())
        except InvalidTokenError:
            return problem_response(
                status=401,
                code="unauthorized",
                detail="Falta el access token o no es válido",
                instance=request.url.path,
            )
        if "STAFF" not in token.roles:
            return problem_response(
                status=403,
                code="forbidden",
                detail="La cuenta no tiene acceso de staff",
                instance=request.url.path,
            )
        normalized = username.strip().lower() if username is not None else None
        selected_channels = channel_id or []
        if (normalized is None) == (not selected_channels) or (
            normalized is not None and not _USERNAME_PATTERN.fullmatch(normalized)
        ):
            return problem_response(
                status=422,
                code="invalid_payload",
                detail="Indicá un username o al menos un channelId, pero no ambos",
                instance=request.url.path,
            )
        result = await dependencies.investigation_activity.execute(
            username=normalized,
            channel_ids=selected_channels,
        )
        recent = [
            InvestigationActivityItem(
                channelId=message.scope_id,
                author=message.author_username,
                createdAt=message.created_at,
            )
            for message in result.recent_messages
        ]
        return InvestigationActivityResponse(
            totalMessages=result.total_messages,
            lastMessageAt=recent[0].created_at if recent else None,
            recent=recent,
        )

    return router
