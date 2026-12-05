"""Catálogo de paquetes, saldo e historial de puntos del usuario autenticado."""

from fastapi import APIRouter, Query, Request
from fastapi.responses import JSONResponse

from app.application.errors import PaymentsError
from app.application.port.inbound.points import ListPointsHistoryCommand

from .authentication import authenticated_username
from .dependencies import DependenciesProvider
from .problem_details import problem_response, status_for_code
from .schemas import (
    PROBLEM_RESPONSES,
    LedgerEntryPayload,
    PointPackageList,
    PointPackagePayload,
    PointsBalance,
    PointsHistory,
)

_AUTHENTICATED = {"security": [{"bearerAuth": []}]}


def points_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router REST de puntos."""

    router = APIRouter()

    @router.get(
        "/api/v1/points/packages",
        summary="Listar los paquetes de puntos a la venta",
        tags=["points"],
        response_model=PointPackageList,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 500)},
        openapi_extra=_AUTHENTICATED,
    )
    async def list_packages(request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        if authenticated_username(request, dependencies.token_verifier) is None:
            return unauthorized(request)
        packages = await dependencies.list_point_packages.execute()
        payload = PointPackageList(
            items=[
                PointPackagePayload(
                    id=package.id,
                    points=package.points,
                    price_cents=package.price_cents,
                    currency=package.currency,
                )
                for package in packages
            ]
        )
        return JSONResponse(status_code=200, content=payload.model_dump(mode="json", by_alias=True))

    @router.get(
        "/api/v1/points/balance",
        summary="Consultar el saldo de puntos",
        tags=["points"],
        response_model=PointsBalance,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 500)},
        openapi_extra=_AUTHENTICATED,
    )
    async def get_balance(request: Request) -> JSONResponse:
        dependencies = get_dependencies()
        username = authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return unauthorized(request)
        balance = await dependencies.get_points_balance.execute(username)
        return JSONResponse(status_code=200, content=PointsBalance(balance=balance).model_dump())

    @router.get(
        "/api/v1/points/history",
        summary="Listar el historial de movimientos de puntos",
        description="Devuelve los movimientos del usuario, los más recientes primero.",
        tags=["points"],
        response_model=PointsHistory,
        responses={code: PROBLEM_RESPONSES[code] for code in (401, 422, 500)},
        openapi_extra=_AUTHENTICATED,
    )
    async def list_history(
        request: Request, limit: int | None = Query(default=None)
    ) -> JSONResponse:
        dependencies = get_dependencies()
        username = authenticated_username(request, dependencies.token_verifier)
        if username is None:
            return unauthorized(request)
        try:
            entries = await dependencies.list_points_history.execute(
                ListPointsHistoryCommand(username=username, limit=limit)
            )
        except PaymentsError as error:
            return payments_problem(request, error)
        payload = PointsHistory(
            items=[
                LedgerEntryPayload(
                    id=entry.id,
                    points=entry.points,
                    reason=entry.reason,
                    package_id=entry.package_id,
                    created_at=entry.created_at,
                    purchase_id=entry.purchase_id,
                    refundable_until=entry.refundable_until,
                )
                for entry in entries
            ]
        )
        return JSONResponse(status_code=200, content=payload.model_dump(mode="json", by_alias=True))

    return router


def unauthorized(request: Request) -> JSONResponse:
    return problem_response(
        status=401,
        code="unauthorized",
        detail="Falta el access token o no es válido",
        instance=request.url.path,
    )


def payments_problem(request: Request, error: PaymentsError) -> JSONResponse:
    return problem_response(
        status=status_for_code(error.code),
        code=error.code,
        detail=str(error),
        instance=request.url.path,
    )
