"""Protocolo WebSocket de mensajería: conexión, suscripción, envío, edición y entrega en vivo.

Los frames son JSON con un campo discriminante `type`. El access token viaja en el query
string porque el navegador no permite headers en un WebSocket; se valida en el handshake y la
identidad es siempre el username del token.
"""

import asyncio
import contextlib
import json
from datetime import UTC, datetime
from typing import Annotated, Literal
from uuid import UUID, uuid4

from fastapi import APIRouter, WebSocket, WebSocketDisconnect
from pydantic import BaseModel, ConfigDict, Field, TypeAdapter, ValidationError

from app.application.errors import (
    MessagingError,
    ServerWatchUnavailableError,
    UploadReservationUnavailable,
)
from app.application.model.channel_access import ChannelAccess
from app.application.model.message import Message
from app.application.port.inbound.channel_messaging import (
    DeleteChannelMessageCommand,
    EditChannelMessageCommand,
    SendChannelMessageCommand,
    SubscribeChannelCommand,
    ToggleMessageReactionCommand,
)
from app.application.port.inbound.direct_messages import (
    DeleteDirectMessageCommand,
    EditDirectMessageCommand,
    SendDirectMessageCommand,
)
from app.core.logging import get_logger
from app.core.security import InvalidTokenError

from .dependencies import DependenciesProvider, MessagingDependencies
from .frames import (
    ack_frame,
    error_frame,
    message_created_frame,
    message_deleted_frame,
    message_updated_frame,
    pong_frame,
    presence_statuses_frame,
    ready_frame,
    resync_required_frame,
    server_watch_ack_frame,
    subscribed_frame,
)

log = get_logger()

TOKEN_QUERY_PARAM = "access_token"
TOKEN_CLOSE_CODE = 4401
DELTA_TOO_LARGE_REASON = "delta_too_large"


class _ClientFrame(BaseModel):
    model_config = ConfigDict(populate_by_name=True)


class SubscribeFrame(_ClientFrame):
    type: Literal["subscribe"]
    channel_id: UUID = Field(alias="channelId")
    after_seq: int | None = Field(default=None, alias="afterSeq", ge=0)
    after_change_seq: int | None = Field(default=None, alias="afterChangeSeq", ge=0)


class UnsubscribeFrame(_ClientFrame):
    type: Literal["unsubscribe"]
    channel_id: UUID = Field(alias="channelId")


class SendMessageFrame(_ClientFrame):
    type: Literal["message.send"]
    channel_id: UUID = Field(alias="channelId")
    content: str
    nonce: UUID
    attachment_upload_id: UUID | None = Field(default=None, alias="attachmentUploadId")


class SendDirectMessageFrame(_ClientFrame):
    type: Literal["dm.send"]
    recipient_username: str = Field(alias="recipientUsername")
    content: str
    nonce: UUID
    attachment_upload_id: UUID | None = Field(default=None, alias="attachmentUploadId")


class EditMessageFrame(_ClientFrame):
    type: Literal["message.edit"]
    message_id: UUID = Field(alias="messageId")
    content: str
    nonce: UUID


class DeleteMessageFrame(_ClientFrame):
    type: Literal["message.delete"]
    message_id: UUID = Field(alias="messageId")
    nonce: UUID


class ToggleReactionFrame(_ClientFrame):
    type: Literal["reaction.toggle"]
    message_id: UUID = Field(alias="messageId")
    emoji: str = Field(min_length=1, max_length=32)
    nonce: UUID


class EditDirectMessageFrame(_ClientFrame):
    type: Literal["dm.edit"]
    message_id: UUID = Field(alias="messageId")
    content: str
    nonce: UUID


class DeleteDirectMessageFrame(_ClientFrame):
    type: Literal["dm.delete"]
    message_id: UUID = Field(alias="messageId")
    nonce: UUID


class PingFrame(_ClientFrame):
    type: Literal["ping"]


class WatchRefreshFrame(_ClientFrame):
    """Recarga los canales observados: el cliente lo envía al entrar a un servidor o al ver
    un canal nuevo, porque la lista se resuelve al conectar."""

    type: Literal["watch.refresh"]


class ServerWatchSetFrame(_ClientFrame):
    type: Literal["server.watch.set"]
    server_id: UUID | None = Field(alias="serverId")
    request_id: UUID = Field(alias="requestId")


class PresenceQueryFrame(_ClientFrame):
    """Pide el estado de actividad visible de una lista de usuarios."""

    type: Literal["presence.query"]
    request_id: UUID = Field(alias="requestId")
    usernames: list[str] = Field(min_length=1, max_length=100)


class PrepareMessageUploadFrame(_ClientFrame):
    type: Literal["attachment.prepare"]
    request_id: UUID = Field(alias="requestId")
    filename: str = Field(min_length=1, max_length=255, pattern=r"\S")
    channel_id: UUID | None = Field(default=None, alias="channelId")
    recipient_username: str | None = Field(default=None, alias="recipientUsername")


class CheckMessageUploadFrame(_ClientFrame):
    type: Literal["attachment.check"]
    request_id: UUID = Field(alias="requestId")
    upload_id: UUID = Field(alias="uploadId")
    message_id: UUID | None = Field(default=None, alias="messageId")


AnyClientFrame = Annotated[
    SubscribeFrame
    | UnsubscribeFrame
    | SendMessageFrame
    | SendDirectMessageFrame
    | EditMessageFrame
    | DeleteMessageFrame
    | ToggleReactionFrame
    | EditDirectMessageFrame
    | DeleteDirectMessageFrame
    | PingFrame
    | WatchRefreshFrame
    | ServerWatchSetFrame
    | PrepareMessageUploadFrame
    | CheckMessageUploadFrame
    | PresenceQueryFrame,
    Field(discriminator="type"),
]
_FRAME_ADAPTER: TypeAdapter[AnyClientFrame] = TypeAdapter(AnyClientFrame)


def websocket_router(get_dependencies: DependenciesProvider) -> APIRouter:
    """Construye el router del endpoint WebSocket con dependencias inyectadas."""

    router = APIRouter()

    @router.websocket("/api/v1/ws")
    async def channel_websocket(websocket: WebSocket) -> None:
        token = websocket.query_params.get(TOKEN_QUERY_PARAM)
        dependencies = get_dependencies()
        verified = None
        if token is not None:
            try:
                verified = await dependencies.token_verifier.verify_active(token)
            except InvalidTokenError:
                verified = None

        await websocket.accept()
        if verified is None:
            await websocket.close(code=TOKEN_CLOSE_CODE, reason="invalid or missing token")
            return

        username = verified.username
        dm_binding_acquired = False
        try:
            await dependencies.dm_user_bindings.acquire(username)
            dm_binding_acquired = True
        except Exception:
            # La entrega en vivo de DMs queda degradada; el historial permite recuperarla.
            log.warning("dm_binding_unavailable", username=username, exc_info=True)
        await dependencies.registry.add(websocket, username, verified.session_id)
        presence_id = await _presence_connected(username, dependencies)
        expiry_task = asyncio.create_task(_close_on_expiry(websocket, verified.expires_at))
        try:
            await websocket.send_json(ready_frame(username))
            await _refresh_watched(websocket, username, dependencies)
            while True:
                raw = await websocket.receive_text()
                try:
                    payload = json.loads(raw)
                except json.JSONDecodeError:
                    await websocket.send_json(
                        error_frame("invalid_payload", "El frame no es JSON válido")
                    )
                    continue
                await _handle_frame(websocket, username, payload, dependencies)
        except WebSocketDisconnect:
            log.info("websocket_disconnected", username=username)
        finally:
            expiry_task.cancel()
            await dependencies.registry.remove(websocket)
            await _presence_disconnected(username, presence_id, dependencies)
            if dm_binding_acquired:
                try:
                    await dependencies.dm_user_bindings.release(username)
                except Exception:
                    log.warning("dm_binding_release_failed", username=username, exc_info=True)

    return router


async def _presence_connected(username: str, dependencies: MessagingDependencies) -> str | None:
    """Registra la conexión para el estado de actividad; si falla, el chat sigue funcionando."""
    presence = dependencies.presence
    if presence is None:
        return None
    connection_id = uuid4().hex
    dependencies.presence_connections.add(connection_id, username)
    try:
        await presence.connected(username, connection_id)
    except Exception:
        log.warning("presence_connect_failed", username=username, exc_info=True)
    return connection_id


async def _presence_disconnected(
    username: str, connection_id: str | None, dependencies: MessagingDependencies
) -> None:
    presence = dependencies.presence
    if presence is None or connection_id is None:
        return
    dependencies.presence_connections.remove(connection_id)
    try:
        await presence.disconnected(username, connection_id)
    except Exception:
        # Si no se pudo retirar, la conexión vence sola y la agenda la revisa.
        log.warning("presence_disconnect_failed", username=username, exc_info=True)


async def _close_on_expiry(socket: WebSocket, expires_at: datetime) -> None:
    """Cierra la conexión cuando vence el access token que la autenticó."""
    delay = (expires_at - datetime.now(UTC)).total_seconds()
    if delay > 0:
        await asyncio.sleep(delay)
    with contextlib.suppress(RuntimeError):
        # La conexión pudo cerrarse antes de que venciera el token.
        await socket.close(code=TOKEN_CLOSE_CODE, reason="access token expired")


async def _handle_frame(
    socket: WebSocket,
    username: str,
    payload: object,
    dependencies: MessagingDependencies,
) -> None:
    try:
        frame = _FRAME_ADAPTER.validate_python(payload)
    except ValidationError:
        request_id = None
        if isinstance(payload, dict) and payload.get("type") in (
            "server.watch.set",
            "attachment.prepare",
            "attachment.check",
            "presence.query",
        ):
            raw_request_id = payload.get("requestId")
            if isinstance(raw_request_id, str):
                with contextlib.suppress(ValueError):
                    request_id = UUID(raw_request_id)
        await socket.send_json(
            error_frame("invalid_payload", "Frame inválido", request_id=request_id)
        )
        return

    request_id = (
        frame.request_id
        if isinstance(
            frame,
            (
                ServerWatchSetFrame,
                PrepareMessageUploadFrame,
                CheckMessageUploadFrame,
                PresenceQueryFrame,
            ),
        )
        else None
    )
    try:
        if isinstance(frame, PingFrame):
            await socket.send_json(pong_frame())
        elif isinstance(frame, SubscribeFrame):
            await _handle_subscribe(socket, username, frame, dependencies)
        elif isinstance(frame, UnsubscribeFrame):
            await dependencies.registry.unsubscribe(socket, frame.channel_id)
        elif isinstance(frame, SendMessageFrame):
            await _handle_send(socket, username, frame, dependencies)
        elif isinstance(frame, SendDirectMessageFrame):
            await _handle_send_direct(socket, username, frame, dependencies)
        elif isinstance(frame, EditMessageFrame):
            await _handle_edit(socket, username, frame, dependencies)
        elif isinstance(frame, DeleteMessageFrame):
            await _handle_delete(socket, username, frame, dependencies)
        elif isinstance(frame, ToggleReactionFrame):
            await _handle_reaction(socket, username, frame, dependencies)
        elif isinstance(frame, EditDirectMessageFrame):
            await _handle_edit_direct(socket, username, frame, dependencies)
        elif isinstance(frame, DeleteDirectMessageFrame):
            await _handle_delete_direct(socket, username, frame, dependencies)
        elif isinstance(frame, WatchRefreshFrame):
            await _refresh_watched(socket, username, dependencies)
        elif isinstance(frame, PrepareMessageUploadFrame):
            await _prepare_upload(socket, username, frame, dependencies)
        elif isinstance(frame, CheckMessageUploadFrame):
            if frame.message_id is None:
                uploads = dependencies.prepare_message_upload
                if uploads is None:
                    raise UploadReservationUnavailable("La carga de adjuntos no está disponible")
                status = await uploads.status(username, frame.upload_id)
            else:
                check = dependencies.check_linked_message_upload
                if check is None:
                    raise UploadReservationUnavailable("La carga de adjuntos no está disponible")
                status = await check.execute(username, frame.message_id, frame.upload_id)
            await socket.send_json(
                {
                    "type": "attachment.status",
                    "requestId": str(frame.request_id),
                    "uploadId": str(frame.upload_id),
                    "status": status.lower(),
                }
            )
        elif isinstance(frame, PresenceQueryFrame):
            presence = dependencies.presence
            if presence is None:
                await socket.send_json(
                    error_frame(
                        "presence_unavailable",
                        "El estado de actividad no está disponible",
                        request_id=frame.request_id,
                    )
                )
                return
            statuses = await presence.statuses(frame.usernames)
            await socket.send_json(presence_statuses_frame(frame.request_id, dict(statuses)))
        elif isinstance(frame, ServerWatchSetFrame):
            access = dependencies.server_watch_access
            if access is None:
                raise ServerWatchUnavailableError("La observación de servidores no está disponible")
            await dependencies.registry.set_server_watch(socket, frame.server_id, access)
            await socket.send_json(server_watch_ack_frame(frame.server_id, frame.request_id))
    except MessagingError as error:
        await socket.send_json(
            error_frame(
                error.code, str(error), getattr(frame, "nonce", None), request_id=request_id
            )
        )
    except Exception:
        log.error(
            "websocket_frame_failed",
            username=username,
            frame_type=frame.type,
            exc_info=True,
        )
        with contextlib.suppress(Exception):
            await socket.send_json(
                error_frame(
                    "internal_error",
                    "Error interno al procesar el frame",
                    getattr(frame, "nonce", None),
                    request_id=request_id,
                )
            )


async def _prepare_upload(
    socket: WebSocket,
    actor: str,
    frame: PrepareMessageUploadFrame,
    dependencies: MessagingDependencies,
) -> None:
    if (frame.channel_id is None) == (frame.recipient_username is None):
        await socket.send_json(
            error_frame("invalid_payload", "Indicá un destino", request_id=frame.request_id)
        )
        return
    prepare = dependencies.prepare_message_upload
    if prepare is None:
        raise UploadReservationUnavailable("La carga de adjuntos no está disponible")
    if frame.channel_id is not None:
        grant = await prepare.for_channel(actor, frame.request_id, frame.channel_id, frame.filename)
    else:
        assert frame.recipient_username is not None
        grant = await prepare.for_dm(
            actor, frame.request_id, frame.recipient_username, frame.filename
        )
    await socket.send_json(
        {
            "type": "attachment.prepared",
            "requestId": str(frame.request_id),
            "uploadId": str(grant.upload_id),
            "method": "PUT",
            "url": grant.url,
            "headers": grant.headers,
            "expiresAt": grant.expires_at.isoformat(),
        }
    )


async def _refresh_watched(
    socket: WebSocket,
    username: str,
    dependencies: MessagingDependencies,
) -> None:
    """Best-effort: si Server Service no responde, la conexión sigue sin avisos de actividad y
    el cliente se pone al día con `GET /channels/read-states`."""
    try:
        channels = await dependencies.list_watched_channels.execute(username)
    except MessagingError:
        log.warning("watched_channels_unavailable", username=username, exc_info=True)
        return
    await dependencies.registry.watch(socket, channels)


async def _handle_subscribe(
    socket: WebSocket,
    username: str,
    frame: SubscribeFrame,
    dependencies: MessagingDependencies,
) -> None:
    added = False

    async def on_authorized(access: ChannelAccess) -> None:
        nonlocal added
        # Se guarda el servidor del canal para poder cortar la suscripción si el usuario deja de
        # ser miembro (ver `ConnectionRegistry.revoke_server_access`).
        added = await dependencies.registry.subscribe(socket, frame.channel_id, access.server_id)

    try:
        result = await dependencies.subscribe_channel.execute(
            SubscribeChannelCommand(
                channel_id=frame.channel_id,
                username=username,
                after_seq=frame.after_seq,
                after_change_seq=frame.after_change_seq,
            ),
            on_authorized=on_authorized,
        )
    except MessagingError as error:
        # Solo se revierte el alta creada por esta llamada; una suscripción previa no se toca.
        if added:
            await dependencies.registry.unsubscribe(socket, frame.channel_id)
        await socket.send_json(error_frame(error.code, str(error)))
        return
    await socket.send_json(subscribed_frame(frame.channel_id, resynced=result.resynced))
    if result.resync_required:
        await socket.send_json(resync_required_frame(frame.channel_id, DELTA_TOO_LARGE_REASON))
        return
    for message in result.delta:
        await socket.send_json(
            _delta_frame(
                message,
                after_seq=frame.after_seq or 0,
            )
        )


def _delta_frame(message: Message, *, after_seq: int) -> dict[str, object]:
    """Distingue un alta nueva de un cambio sobre un mensaje que el cliente ya tenía."""
    if message.is_deleted:
        return message_deleted_frame(message)
    if message.seq is not None and message.seq > after_seq:
        return message_created_frame(message)
    return message_updated_frame(message)


async def _handle_send(
    socket: WebSocket,
    username: str,
    frame: SendMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.send_channel_message.execute(
            SendChannelMessageCommand(
                channel_id=frame.channel_id,
                author_username=username,
                content=frame.content,
                nonce=frame.nonce,
                attachment_upload_id=frame.attachment_upload_id,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message))


async def _handle_send_direct(
    socket: WebSocket,
    username: str,
    frame: SendDirectMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.send_direct_message.execute(
            SendDirectMessageCommand(
                author_username=username,
                recipient_username=frame.recipient_username,
                content=frame.content,
                nonce=frame.nonce,
                attachment_upload_id=frame.attachment_upload_id,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message, conversation_id=message.scope_id))


async def _handle_edit(
    socket: WebSocket,
    username: str,
    frame: EditMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.edit_channel_message.execute(
            EditChannelMessageCommand(
                message_id=frame.message_id,
                username=username,
                content=frame.content,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message))


async def _handle_edit_direct(
    socket: WebSocket,
    username: str,
    frame: EditDirectMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.edit_direct_message.execute(
            EditDirectMessageCommand(
                message_id=frame.message_id,
                username=username,
                content=frame.content,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message, conversation_id=message.scope_id))


async def _handle_delete_direct(
    socket: WebSocket,
    username: str,
    frame: DeleteDirectMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.delete_direct_message.execute(
            DeleteDirectMessageCommand(
                message_id=frame.message_id,
                username=username,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message, conversation_id=message.scope_id))


async def _handle_delete(
    socket: WebSocket,
    username: str,
    frame: DeleteMessageFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        message = await dependencies.delete_channel_message.execute(
            DeleteChannelMessageCommand(
                message_id=frame.message_id,
                username=username,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(ack_frame(frame.nonce, message))


async def _handle_reaction(
    socket: WebSocket,
    username: str,
    frame: ToggleReactionFrame,
    dependencies: MessagingDependencies,
) -> None:
    try:
        update = await dependencies.toggle_message_reaction.execute(
            ToggleMessageReactionCommand(
                message_id=frame.message_id,
                username=username,
                emoji=frame.emoji,
            )
        )
    except MessagingError as error:
        await socket.send_json(error_frame(error.code, str(error), frame.nonce))
        return
    await socket.send_json(
        {
            "type": "ack",
            "nonce": str(frame.nonce),
            "messageId": str(update.message_id),
            "seq": update.message_seq,
        }
    )
