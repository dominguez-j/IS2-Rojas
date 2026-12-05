import json
import re
from collections.abc import Awaitable, Callable, Iterator
from contextlib import contextmanager
from time import monotonic
from typing import Annotated, Literal, Self
from uuid import UUID, uuid4

from fastapi import Depends, FastAPI, Header, HTTPException, Path, Request, Response
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import AwareDatetime, BaseModel, ConfigDict, Field, model_validator
from starlette.types import Lifespan

from app.adapter.inbound.web.session_auth import (
    InvalidSession,
    SessionIdentity,
    gateway_identity,
    gateway_installation_id,
)
from app.adapter.web_push_endpoint import allowed_web_push_host
from app.application.model.chat_push import PushMute
from app.application.port.outbound.push_installation_repository import (
    InstallationConflict,
    InstallationNotFound,
    InstallationSessionRevoked,
    InstallationStoreUnavailable,
    InstallationTokenConflict,
    LegacyInstallationDisabled,
    LinkedInstallationScope,
    PushPlatform,
    PushProvider,
)
from app.application.service.chat_push import SendChatPush, mute_duration
from app.application.service.push_installations import LinkedPushInstallations, PushInstallations
from app.core.logging import get_logger

_INSTALLATION_PREFIX = "/api/v1/notifications/installations/"
_INSTALLATION_PATH = _INSTALLATION_PREFIX + "{installation_id}"
_DESTINATION_PREFIX = "/api/v1/notifications/destinations/"
_DESTINATION_PATH = _DESTINATION_PREFIX + "{destination_id}"
_ASSOCIATION_PATH = _DESTINATION_PATH + "/association"
_LINKED_RESPONSE_HEADERS = {
    "ETag": {"schema": {"type": "string"}},
    "Cache-Control": {"schema": {"type": "string", "example": "no-store"}},
}
log = get_logger(__name__)


def _request_id(value: str | None) -> str:
    if value is not None and len(value) == 36:
        try:
            return str(UUID(value))
        except ValueError:
            pass
    return str(uuid4())


class InstallationPauseBody(BaseModel):
    paused: bool


class InstallationLeaseResponse(BaseModel):
    expiresAt: AwareDatetime
    paused: bool
    active: bool


class PushRegistrationBody(BaseModel):
    model_config = ConfigDict(extra="forbid")

    platform: PushPlatform
    token: str = Field(min_length=1, max_length=2048)
    provider: PushProvider = "expo"

    @model_validator(mode="after")
    def validate_provider_token(self) -> Self:
        if self.provider == "expo":
            expo_token = re.fullmatch(
                r"(ExpoPushToken|ExponentPushToken)\[[A-Za-z0-9_-]+\]", self.token
            )
            if self.platform not in {"android", "ios"} or not expo_token:
                raise ValueError("Token de Expo inválido")
            return self

        if self.platform != "web":
            raise ValueError("Web Push requiere platform web")
        try:
            subscription = json.loads(self.token)
            endpoint = subscription["endpoint"]
            keys = subscription["keys"]
            p256dh = keys["p256dh"]
            auth = keys["auth"]
        except (KeyError, TypeError, json.JSONDecodeError) as error:
            raise ValueError("Suscripción Web Push inválida") from error
        if (
            not isinstance(endpoint, str)
            or allowed_web_push_host(endpoint) is None
            or not isinstance(p256dh, str)
            or not p256dh
            or not isinstance(auth, str)
            or not auth
        ):
            raise ValueError("Suscripción Web Push inválida")
        self.token = json.dumps(
            {"endpoint": endpoint, "keys": {"auth": auth, "p256dh": p256dh}},
            separators=(",", ":"),
            sort_keys=True,
        )
        if len(self.token) > 2048:
            raise ValueError("Suscripción Web Push demasiado larga")
        return self


def _version(if_match: str | None) -> UUID | None:
    if if_match is None:
        return None
    try:
        if len(if_match) != 38 or if_match[0] != '"' or if_match[-1] != '"':
            raise ValueError
        return UUID(if_match[1:-1])
    except ValueError as error:
        raise HTTPException(400, "If-Match inválido") from error


def _required_version(if_match: str | None) -> UUID:
    version = _version(if_match)
    if version is None:
        raise HTTPException(428, "Se requiere If-Match")
    return version


def _version_headers(version: UUID) -> dict[str, str]:
    return {"ETag": f'"{version}"', "Cache-Control": "no-store"}


def _linked_responses(success: int, *, writing: bool = False, conditional: bool = False) -> dict:
    responses = {
        success: {"headers": _LINKED_RESPONSE_HEADERS},
        401: {"description": "Sesión vinculada inválida o ausente"},
        404: {"description": "Destino o asociación no disponible para esta instalación"},
        503: {"description": "Registro multicuenta no disponible"},
    }
    if writing:
        responses.update(
            {
                400: {"description": "If-Match inválido"},
                409: {"description": "Conflicto de destino"},
                412: {"description": "Precondición desactualizada"},
            }
        )
    if conditional:
        responses[428] = {"description": "Se requiere If-Match"}
    return responses


@contextmanager
def _linked_errors() -> Iterator[None]:
    try:
        yield
    except InstallationNotFound as error:
        raise HTTPException(404, "Asociación o destino no disponible") from error
    except InstallationSessionRevoked as error:
        raise HTTPException(
            401, "Sesión inválida", headers={"WWW-Authenticate": "Bearer"}
        ) from error
    except InstallationTokenConflict as error:
        raise HTTPException(409, "Conflicto de destino") from error
    except InstallationConflict as error:
        raise HTTPException(412, "Versión desactualizada") from error


class UserMuteBody(BaseModel):
    model_config = ConfigDict(extra="forbid")
    duration: str = Field(max_length=9)


class UserMuteResponse(BaseModel):
    muted: bool
    mutedUntil: AwareDatetime | None

    @classmethod
    def from_mute(cls, mute: PushMute | None) -> "UserMuteResponse":
        return cls(muted=mute is not None, mutedUntil=mute.muted_until if mute else None)


MuteTarget = Annotated[str, Path(pattern=r"^[a-z0-9._-]{3,22}$")]
_USER_MUTE_PATH = "/api/v1/notifications/mutes/user/{target_username}"


def push_installation_api(
    get_installations: Callable[[], PushInstallations | None],
    *,
    lifespan: Lifespan[FastAPI] | None = None,
    get_chat_push: Callable[[], SendChatPush | None] = lambda: None,
    channel_mutes_enabled: bool = False,
) -> FastAPI:
    api = FastAPI(title="Discordia Notifications Service", lifespan=lifespan, redoc_url=None)

    @api.middleware("http")
    async def log_installation_request(
        request: Request, call_next: Callable[[Request], Awaitable[Response]]
    ) -> Response:
        if not request.url.path.startswith((_INSTALLATION_PREFIX, _DESTINATION_PREFIX)):
            return await call_next(request)

        request_id = _request_id(request.headers.get("x-request-id"))
        method = request.method if request.method in {"PUT", "DELETE"} else "OTHER"
        started = monotonic()
        log.trace("push.installation.http.started", request_id=request_id, http_method=method)
        try:
            response = await call_next(request)
        except Exception as error:
            log.error(
                "push.installation.http.failed",
                request_id=request_id,
                http_method=method,
                outcome="technical_failure",
                error_type=type(error).__name__,
            )
            return JSONResponse(
                {"detail": "Error interno de registro"},
                status_code=500,
                headers={"X-Request-Id": request_id},
            )

        code = response.status_code
        emit = log.warning if code >= 500 else log.info
        emit(
            "push.installation.http.completed",
            request_id=request_id,
            http_method=method,
            status_code=code,
            duration_ms=round((monotonic() - started) * 1000),
            outcome="technical_failure"
            if code >= 500
            else "rejected"
            if code >= 400
            else "success",
            reason=getattr(request.state, "failure_reason", None),
            error_type=getattr(request.state, "error_type", None),
        )
        response.headers["X-Request-Id"] = request_id
        return response

    async def authenticated_session(
        request: Request,
    ) -> SessionIdentity:
        try:
            return gateway_identity(request.headers)
        except InvalidSession as error:
            request.state.failure_reason = "INVALID_GATEWAY_PRINCIPAL"
            raise HTTPException(401, "Identidad de Gateway ausente o inválida") from error

    def installation_service(request: Request) -> PushInstallations:
        service = get_installations()
        if service is None:
            request.state.failure_reason = "REGISTRY_NOT_READY"
            raise HTTPException(503, "Registro de instalaciones no disponible")
        return service

    def linked_service(
        service: Annotated[PushInstallations, Depends(installation_service)],
    ) -> LinkedPushInstallations:
        if service.linked is None:
            raise HTTPException(503, "Registro de instalaciones no disponible")
        return service.linked

    def linked_scope(
        destination_id: UUID,
        request: Request,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
    ) -> LinkedInstallationScope:
        try:
            installation = gateway_installation_id(request.headers)
        except InvalidSession as error:
            raise HTTPException(401, "Instalación autenticada requerida") from error
        return service.scope(destination_id, identity.username, identity.session_id, installation)

    @api.get(_DESTINATION_PATH, status_code=204, responses=_linked_responses(204))
    async def read_transport(
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
    ) -> Response:
        with _linked_errors():
            version = await service.get_transport(scope)
        return Response(status_code=204, headers=_version_headers(version))

    @api.put(_DESTINATION_PATH, status_code=204, responses=_linked_responses(204, writing=True))
    async def write_transport(
        body: PushRegistrationBody,
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        with _linked_errors():
            version = await service.put_transport(
                scope, body.platform, body.provider, body.token, _version(if_match)
            )
        return Response(status_code=204, headers=_version_headers(version))

    @api.get(_ASSOCIATION_PATH, responses=_linked_responses(200))
    async def read_association(
        response: Response,
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
    ) -> InstallationLeaseResponse:
        with _linked_errors():
            lease = await service.get_association(scope)
        response.headers.update(_version_headers(lease.version))
        return InstallationLeaseResponse(
            expiresAt=lease.expires_at, paused=lease.paused, active=lease.active
        )

    @api.put(_ASSOCIATION_PATH, responses=_linked_responses(200, writing=True))
    async def renew_association(
        response: Response,
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> InstallationLeaseResponse:
        with _linked_errors():
            lease = await service.renew_association(scope, _version(if_match))
        response.headers.update(_version_headers(lease.version))
        return InstallationLeaseResponse(
            expiresAt=lease.expires_at, paused=lease.paused, active=lease.active
        )

    @api.patch(
        _ASSOCIATION_PATH,
        status_code=204,
        responses=_linked_responses(204, writing=True, conditional=True),
    )
    async def pause_association(
        body: InstallationPauseBody,
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        with _linked_errors():
            version = await service.set_paused(scope, _required_version(if_match), body.paused)
        return Response(status_code=204, headers=_version_headers(version))

    @api.delete(
        _ASSOCIATION_PATH,
        status_code=204,
        responses=_linked_responses(204, writing=True, conditional=True),
    )
    async def remove_association(
        scope: Annotated[LinkedInstallationScope, Depends(linked_scope)],
        service: Annotated[LinkedPushInstallations, Depends(linked_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        with _linked_errors():
            version = await service.remove(scope, _required_version(if_match))
        return Response(status_code=204, headers=_version_headers(version))

    @api.exception_handler(RequestValidationError)
    async def invalid_input(request: Request, _: RequestValidationError) -> JSONResponse:
        request.state.failure_reason = "INVALID_REQUEST"
        return JSONResponse({"detail": "Datos de instalación inválidos"}, status_code=422)

    @api.exception_handler(InstallationStoreUnavailable)
    async def registry_unavailable(
        request: Request, error: InstallationStoreUnavailable
    ) -> JSONResponse:
        request.state.failure_reason = "INSTALLATION_STORE_UNAVAILABLE"
        request.state.error_type = type(error.__cause__ or error).__name__
        return JSONResponse({"detail": "Registro de instalaciones no disponible"}, status_code=503)

    @api.exception_handler(LegacyInstallationDisabled)
    async def legacy_registration_disabled(
        request: Request, _: LegacyInstallationDisabled
    ) -> JSONResponse:
        request.state.failure_reason = "LEGACY_INSTALLATION_DISABLED"
        return JSONResponse(
            {"detail": "Actualizá el cliente para registrar notificaciones"}, status_code=410
        )

    def chat_service() -> SendChatPush:
        service = get_chat_push()
        if service is None:
            raise HTTPException(503, "Preferencias push no disponibles")
        return service

    @api.put(_USER_MUTE_PATH)
    async def set_user_mute(
        target_username: MuteTarget,
        body: UserMuteBody,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[SendChatPush, Depends(chat_service)],
    ) -> UserMuteResponse:
        try:
            duration = mute_duration(body.duration)
        except ValueError as error:
            raise HTTPException(422, "Duración de silencio inválida") from error
        mute = await service.mute_user(identity.username, target_username, duration)
        return UserMuteResponse.from_mute(mute)

    @api.get(_USER_MUTE_PATH)
    async def get_user_mute(
        target_username: MuteTarget,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[SendChatPush, Depends(chat_service)],
    ) -> UserMuteResponse:
        mute = await service.user_mute(identity.username, target_username)
        return UserMuteResponse.from_mute(mute)

    @api.delete(_USER_MUTE_PATH, status_code=204)
    async def delete_user_mute(
        target_username: MuteTarget,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[SendChatPush, Depends(chat_service)],
    ) -> Response:
        await service.unmute_user(identity.username, target_username)
        return Response(status_code=204)

    if channel_mutes_enabled:
        scope_path = "/api/v1/notifications/mutes/{scope}/{target_id}"

        @api.put(scope_path)
        async def set_scope_mute(
            scope: Literal["server", "channel"],
            target_id: UUID,
            body: UserMuteBody,
            identity: Annotated[SessionIdentity, Depends(authenticated_session)],
            service: Annotated[SendChatPush, Depends(chat_service)],
        ) -> UserMuteResponse:
            try:
                duration = mute_duration(body.duration)
            except ValueError as error:
                raise HTTPException(422, "Duración de silencio inválida") from error
            mute = await service.mute_channel_scope(identity.username, scope, target_id, duration)
            return UserMuteResponse.from_mute(mute)

        @api.get(scope_path)
        async def get_scope_mute(
            scope: Literal["server", "channel"],
            target_id: UUID,
            identity: Annotated[SessionIdentity, Depends(authenticated_session)],
            service: Annotated[SendChatPush, Depends(chat_service)],
        ) -> UserMuteResponse:
            return UserMuteResponse.from_mute(
                await service.channel_mute(identity.username, scope, target_id)
            )

        @api.delete(scope_path, status_code=204)
        async def delete_scope_mute(
            scope: Literal["server", "channel"],
            target_id: UUID,
            identity: Annotated[SessionIdentity, Depends(authenticated_session)],
            service: Annotated[SendChatPush, Depends(chat_service)],
        ) -> Response:
            await service.unmute_channel_scope(identity.username, scope, target_id)
            return Response(status_code=204)

    @api.get(_INSTALLATION_PATH)
    async def get_lease(
        installation_id: UUID,
        response: Response,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[PushInstallations, Depends(installation_service)],
    ) -> InstallationLeaseResponse:
        try:
            lease = await service.get_lease(installation_id, identity.username, identity.session_id)
        except InstallationNotFound as error:
            raise HTTPException(404, "Instalación no asociada a la cuenta") from error
        response.headers["ETag"] = f'"{lease.version}"'
        response.headers["Cache-Control"] = "no-store"
        return InstallationLeaseResponse(
            expiresAt=lease.expires_at, paused=lease.paused, active=lease.active
        )

    @api.patch(_INSTALLATION_PATH, status_code=204)
    async def set_paused(
        installation_id: UUID,
        body: InstallationPauseBody,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[PushInstallations, Depends(installation_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        expected_version = _version(if_match)
        if expected_version is None:
            raise HTTPException(428, "Se requiere If-Match")
        try:
            version = await service.set_paused(
                installation_id,
                identity.username,
                identity.session_id,
                expected_version,
                body.paused,
            )
        except InstallationNotFound as error:
            raise HTTPException(404, "Instalación no asociada a la cuenta") from error
        except InstallationSessionRevoked as error:
            raise HTTPException(
                401, "Sesión inválida", headers={"WWW-Authenticate": "Bearer"}
            ) from error
        except InstallationConflict as error:
            raise HTTPException(412, "Versión de instalación desactualizada") from error
        return Response(
            status_code=204, headers={"ETag": f'"{version}"', "Cache-Control": "no-store"}
        )

    @api.put(
        _INSTALLATION_PATH,
        status_code=204,
        responses={
            204: {"headers": {"ETag": {"schema": {"type": "string"}}}},
            400: {"description": "If-Match inválido"},
            401: {"description": "Sesión inválida o revocada"},
            409: {"description": "Token registrado en otra instalación"},
            412: {"description": "Versión de instalación desactualizada"},
            503: {"description": "Registro o verificación de sesión no disponible"},
        },
    )
    async def register(
        request: Request,
        installation_id: UUID,
        body: PushRegistrationBody,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[PushInstallations, Depends(installation_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        expected_version = _version(if_match)
        try:
            version = await service.register(
                installation_id,
                identity.username,
                identity.session_id,
                body.platform,
                body.token,
                expected_version,
                provider=body.provider,
            )
        except InstallationSessionRevoked as error:
            request.state.failure_reason = "PERSISTED_SESSION_REVOCATION"
            raise HTTPException(
                401, "Sesión inválida", headers={"WWW-Authenticate": "Bearer"}
            ) from error
        except InstallationTokenConflict as error:
            request.state.failure_reason = "TOKEN_CONFLICT"
            raise HTTPException(409, "Token registrado en otra instalación") from error
        except InstallationConflict as error:
            request.state.failure_reason = "STALE_INSTALLATION_VERSION"
            raise HTTPException(412, "Versión de instalación desactualizada") from error
        return Response(
            status_code=204, headers={"ETag": f'"{version}"', "Cache-Control": "no-store"}
        )

    @api.delete(
        _INSTALLATION_PATH,
        status_code=204,
        responses={
            204: {"headers": {"ETag": {"schema": {"type": "string"}}}},
            400: {"description": "If-Match inválido"},
            401: {"description": "Sesión inválida o revocada"},
            404: {"description": "Instalación no asociada a la sesión"},
            412: {"description": "Versión de instalación desactualizada"},
            428: {"description": "Se requiere If-Match"},
            503: {"description": "Registro o verificación de sesión no disponible"},
        },
    )
    async def unregister(
        request: Request,
        installation_id: UUID,
        identity: Annotated[SessionIdentity, Depends(authenticated_session)],
        service: Annotated[PushInstallations, Depends(installation_service)],
        if_match: Annotated[str | None, Header()] = None,
    ) -> Response:
        expected_version = _version(if_match)
        if expected_version is None:
            request.state.failure_reason = "MISSING_IF_MATCH"
            raise HTTPException(428, "Se requiere If-Match")
        try:
            version = await service.unregister(
                installation_id, identity.username, identity.session_id, expected_version
            )
        except InstallationNotFound as error:
            request.state.failure_reason = "INSTALLATION_NOT_FOUND"
            raise HTTPException(404, "Instalación no asociada a la sesión") from error
        except InstallationConflict as error:
            request.state.failure_reason = "STALE_INSTALLATION_VERSION"
            raise HTTPException(412, "Versión de instalación desactualizada") from error
        return Response(
            status_code=204, headers={"ETag": f'"{version}"', "Cache-Control": "no-store"}
        )

    base_openapi = api.openapi

    def gateway_openapi() -> dict:
        # This document is consumed by Gateway's Swagger UI. Authentication is
        # enforced there; declaring it keeps Try it out sending the user's JWT.
        schema = base_openapi()
        schema.setdefault("components", {}).setdefault("securitySchemes", {})["HTTPBearer"] = {
            "type": "http",
            "scheme": "bearer",
            "bearerFormat": "JWT",
            "description": "JWT de usuario validado exclusivamente por Gateway.",
        }
        for path, operations in schema["paths"].items():
            if path.startswith("/api/v1/notifications"):
                for operation in operations.values():
                    if isinstance(operation, dict) and "responses" in operation:
                        operation["security"] = [{"HTTPBearer": []}]
        return schema

    api.openapi = gateway_openapi
    return api
