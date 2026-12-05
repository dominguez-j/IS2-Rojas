"""Registro de sockets locales agrupados por canal."""

import asyncio
from collections.abc import Callable
from dataclasses import dataclass, field
from datetime import datetime
from uuid import UUID

from fastapi import WebSocket

from app.application.errors import ServerWatchUnavailableError, TooManySubscriptionsError
from app.application.model.message import Message, ReactionUpdate
from app.application.model.notification import (
    Audience,
    NotificationFrame,
    ServerAudience,
    UserAudience,
)
from app.application.model.read_state import VisibleChannel
from app.application.port.outbound.channel_bindings import ChannelBindings
from app.application.port.outbound.server_watch import ServerWatchAccess, ServerWatchBindings

from .frames import (
    channel_activity_frame,
    deleted_tombstone_frame,
    dm_deleted_tombstone_frame,
    mention_created_frame,
    message_created_frame,
    message_updated_frame,
    reaction_updated_frame,
)
from .notification_dispatch import AudienceDispatcherFactory, NotificationInterests


@dataclass(slots=True)
class _Connection:
    socket: WebSocket
    username: str
    session_id: UUID
    channel_ids: set[UUID] = field(default_factory=set)
    # Canal suscrito → su servidor, para poder cortar las suscripciones de un servidor puntual.
    subscribed_servers: dict[UUID, UUID] = field(default_factory=dict)
    # Canal → servidor de los que la conexión recibe `channel.activity` sin estar suscrita.
    watched: dict[UUID, UUID] = field(default_factory=dict)
    watched_server_id: UUID | None = None


def _username_key(username: str) -> str:
    return username.strip().lower()


SESSION_REVOKED_CLOSE_CODE = 4401


class ConnectionRegistry:
    """Sockets locales agrupados por canal, con un límite de suscripciones por conexión.

    Además de las suscripciones (mensajes completos del canal abierto), cada conexión observa
    todos los canales que ve: de esos solo recibe `channel.activity`, para los indicadores de no
    leídos, sin el tope de suscripciones ni una autorización por canal.
    """

    def __init__(
        self,
        *,
        max_subscriptions: int,
        bindings: ChannelBindings,
        server_watch_bindings: ServerWatchBindings | None = None,
    ) -> None:
        self._connections: dict[WebSocket, _Connection] = {}
        self._by_username: dict[str, set[WebSocket]] = {}
        self._by_session: dict[UUID, set[WebSocket]] = {}
        self._lock = asyncio.Lock()
        self._max_subscriptions = max_subscriptions
        self._bindings = bindings
        self._server_watch_bindings = server_watch_bindings

    async def add(self, socket: WebSocket, username: str, session_id: UUID) -> None:
        async with self._lock:
            self._connections[socket] = _Connection(
                socket=socket,
                username=username,
                session_id=session_id,
            )
            self._by_username.setdefault(_username_key(username), set()).add(socket)
            self._by_session.setdefault(session_id, set()).add(socket)

    async def remove(self, socket: WebSocket) -> None:
        async with self._lock:
            connection = self._connections.pop(socket, None)
            if connection is None:
                return
            sockets = self._by_username.get(_username_key(connection.username))
            if sockets is not None:
                sockets.discard(socket)
                if not sockets:
                    self._by_username.pop(_username_key(connection.username), None)
            session_sockets = self._by_session.get(connection.session_id)
            if session_sockets is not None:
                session_sockets.discard(socket)
                if not session_sockets:
                    self._by_session.pop(connection.session_id, None)
            subscriptions = list(connection.channel_ids)
            watched = list(connection.watched)

        if connection.watched_server_id is not None and self._server_watch_bindings is not None:
            await self._server_watch_bindings.release(connection.watched_server_id)
        for channel_id in subscriptions:
            await self._bindings.release(channel_id, reason="subscription")
        for channel_id in watched:
            await self._bindings.release(channel_id, reason="watch")

    async def revoke_session(self, session_id: UUID) -> int:
        """Cierra los sockets locales de una sesión revocada.

        El cierre se hace fuera del lock porque puede esperar al cliente. Después se quitan del
        índice solo los sockets que se intentaron cerrar, para que un evento duplicado no los
        vuelva a cerrar y una conexión nueva con el mismo `sid` no se vea afectada.
        """
        async with self._lock:
            sockets = list(self._by_session.get(session_id, set()))
        if not sockets:
            return 0

        closed = 0
        for socket in sockets:
            try:
                await socket.close(code=SESSION_REVOKED_CLOSE_CODE, reason="session revoked")
            except Exception:
                # La conexión pudo haberse cerrado entre el snapshot y el cierre.
                continue
            closed += 1

        async with self._lock:
            current = self._by_session.get(session_id)
            if current is not None:
                current.difference_update(sockets)
                if not current:
                    self._by_session.pop(session_id, None)
        return closed

    async def revoke_server_access(self, username: str, server_id: UUID) -> int:
        """Corta lo que los sockets locales del usuario reciben de un servidor.

        Se usa cuando el usuario deja de ser miembro (baneo, expulsión o salida): sin esto, un
        socket abierto seguía recibiendo los mensajes de los canales suscritos, la actividad de los
        observados y los avisos del servidor, aunque la autorización ya no lo permitiera. El resto
        de la conexión (otros servidores y DMs) sigue igual. Devuelve cuántos sockets cambiaron.
        """
        subscriptions: list[UUID] = []
        watched: list[UUID] = []
        server_watches = 0
        affected = 0
        async with self._lock:
            for socket in self._by_username.get(_username_key(username), set()):
                connection = self._connections.get(socket)
                if connection is None:
                    continue
                lost_subscriptions = [
                    channel_id
                    for channel_id, channel_server in connection.subscribed_servers.items()
                    if channel_server == server_id
                ]
                lost_watched = [
                    channel_id
                    for channel_id, channel_server in connection.watched.items()
                    if channel_server == server_id
                ]
                lost_server_watch = connection.watched_server_id == server_id
                if not lost_subscriptions and not lost_watched and not lost_server_watch:
                    continue
                affected += 1
                for channel_id in lost_subscriptions:
                    connection.subscribed_servers.pop(channel_id, None)
                    if channel_id in connection.channel_ids:
                        connection.channel_ids.discard(channel_id)
                        subscriptions.append(channel_id)
                for channel_id in lost_watched:
                    connection.watched.pop(channel_id, None)
                    watched.append(channel_id)
                if lost_server_watch:
                    connection.watched_server_id = None
                    server_watches += 1

        if self._server_watch_bindings is not None:
            for _ in range(server_watches):
                await self._server_watch_bindings.release(server_id)
        for channel_id in subscriptions:
            await self._bindings.release(channel_id, reason="subscription")
        for channel_id in watched:
            await self._bindings.release(channel_id, reason="watch")
        return affected

    async def session_ids(self) -> list[UUID]:
        """Sesiones con al menos una conexión local, para el fallback por lotes."""
        async with self._lock:
            return list(self._by_session)

    async def set_server_watch(
        self, socket: WebSocket, server_id: UUID | None, access: ServerWatchAccess
    ) -> None:
        """Reemplaza el servidor activo. El lector de cada socket serializa estos comandos."""
        bindings = self._server_watch_bindings
        if bindings is None:
            raise ServerWatchUnavailableError("La observación de servidores no está disponible")

        async with self._lock:
            connection = self._connections.get(socket)
            if connection is None:
                raise ServerWatchUnavailableError("La conexión ya se cerró")
            previous = connection.watched_server_id
            if previous == server_id:
                return
            connection.watched_server_id = None

        if previous is not None:
            await bindings.release(previous)
        if server_id is None:
            return

        await access.authorize_server_watch(server_id, connection.username)
        await bindings.acquire(server_id)
        registered = False
        try:
            async with self._lock:
                if self._connections.get(socket) is not connection:
                    raise ServerWatchUnavailableError("La conexión ya se cerró")
                connection.watched_server_id = server_id
                registered = True
        finally:
            if not registered:
                await bindings.release(server_id)

    async def subscribe(
        self, socket: WebSocket, channel_id: UUID, server_id: UUID | None = None
    ) -> bool:
        """Registra el canal; devuelve si esta llamada lo agregó."""
        async with self._lock:
            connection = self._connections.get(socket)
            if connection is None or channel_id in connection.channel_ids:
                return False
            if len(connection.channel_ids) >= self._max_subscriptions:
                raise TooManySubscriptionsError(
                    f"La conexión supera el máximo de {self._max_subscriptions} canales"
                )

        # El binding se crea antes del alta local para que no se pierda ningún evento entre
        # ambos pasos.
        await self._bindings.acquire(channel_id, reason="subscription")

        added = False
        too_many = False
        release = False
        async with self._lock:
            connection = self._connections.get(socket)
            if connection is None or channel_id in connection.channel_ids:
                release = True
            elif len(connection.channel_ids) >= self._max_subscriptions:
                release = True
                too_many = True
            else:
                connection.channel_ids.add(channel_id)
                if server_id is not None:
                    connection.subscribed_servers[channel_id] = server_id
                added = True

        if release:
            await self._bindings.release(channel_id, reason="subscription")
        if too_many:
            raise TooManySubscriptionsError(
                f"La conexión supera el máximo de {self._max_subscriptions} canales"
            )
        return added

    async def unsubscribe(self, socket: WebSocket, channel_id: UUID) -> None:
        removed = False
        async with self._lock:
            connection = self._connections.get(socket)
            if connection is not None:
                removed = channel_id in connection.channel_ids
                connection.channel_ids.discard(channel_id)
                connection.subscribed_servers.pop(channel_id, None)
        if removed:
            await self._bindings.release(channel_id, reason="subscription")

    async def watch(self, socket: WebSocket, channels: list[VisibleChannel]) -> None:
        """Reemplaza los canales observados por la conexión y ajusta sus bindings."""
        next_watched = {channel.channel_id: channel.server_id for channel in channels}
        async with self._lock:
            connection = self._connections.get(socket)
            if connection is None:
                return
            previous = connection.watched
            added = [channel_id for channel_id in next_watched if channel_id not in previous]
            removed = [channel_id for channel_id in previous if channel_id not in next_watched]
            connection.watched = next_watched

        for channel_id in removed:
            await self._bindings.release(channel_id, reason="watch")
        for channel_id in added:
            try:
                await self._bindings.acquire(channel_id, reason="watch")
            except Exception:
                # Si el broker no está disponible, el canal no queda observado: el próximo
                # `watch.refresh` vuelve a intentar el binding.
                await self._forget_watch(socket, channel_id)
                continue
            if not await self._is_watched(socket, channel_id):
                # La conexión se cerró mientras se creaba el binding.
                await self._bindings.release(channel_id, reason="watch")

    async def _forget_watch(self, socket: WebSocket, channel_id: UUID) -> None:
        async with self._lock:
            connection = self._connections.get(socket)
            if connection is not None:
                connection.watched.pop(channel_id, None)

    async def _is_watched(self, socket: WebSocket, channel_id: UUID) -> bool:
        async with self._lock:
            connection = self._connections.get(socket)
            return connection is not None and channel_id in connection.watched

    async def deliver(self, message: Message) -> None:
        targets: list[tuple[WebSocket, dict[str, object]]] = []
        created = message_created_frame(message)
        async with self._lock:
            for connection in self._connections.values():
                if message.scope_id in connection.channel_ids:
                    targets.append((connection.socket, created))
                elif (
                    message.scope_id in connection.watched
                    and message.author_username != connection.username
                ):
                    server_id = connection.watched[message.scope_id]
                    targets.append((connection.socket, channel_activity_frame(message, server_id)))
        await self._send(targets)

    async def deliver_mention(
        self, message: Message, target_username: str, server_id: UUID
    ) -> None:
        """Entrega la mención solo a las conexiones locales del usuario destinatario."""
        frame = mention_created_frame(message, server_id)
        async with self._lock:
            sockets = list(self._by_username.get(_username_key(target_username), set()))
            targets = [(socket, frame) for socket in sockets]
        await self._send(targets)

    async def deliver_dm(self, message: Message, target_username: str) -> None:
        """Entrega el DM solo a las conexiones locales del usuario destinatario."""
        frame = message_created_frame(message)
        async with self._lock:
            sockets = list(self._by_username.get(_username_key(target_username), set()))
            targets = [(socket, frame) for socket in sockets]
        await self._send(targets)

    async def deliver_dm_updated(self, message: Message, target_username: str) -> None:
        """Entrega la edición de un DM solo a las conexiones locales del usuario destino."""
        frame = message_updated_frame(message)
        async with self._lock:
            sockets = list(self._by_username.get(_username_key(target_username), set()))
            targets = [(socket, frame) for socket in sockets]
        await self._send(targets)

    async def deliver_dm_deleted(
        self,
        *,
        conversation_id: UUID,
        message_id: UUID,
        seq: int,
        deleted_at: datetime,
        target_username: str,
    ) -> None:
        """Entrega el tombstone de un DM solo a las conexiones locales del usuario destino."""
        frame = dm_deleted_tombstone_frame(
            message_id=message_id,
            conversation_id=conversation_id,
            seq=seq,
            deleted_at=deleted_at,
        )
        async with self._lock:
            sockets = list(self._by_username.get(_username_key(target_username), set()))
            targets = [(socket, frame) for socket in sockets]
        await self._send(targets)

    async def deliver_updated(self, message: Message) -> None:
        """Solo a los suscriptos: una edición no es actividad nueva para los no leídos."""
        frame = message_updated_frame(message)
        async with self._lock:
            targets = [
                (connection.socket, frame)
                for connection in self._connections.values()
                if message.scope_id in connection.channel_ids
            ]
        await self._send(targets)

    async def deliver_user_notification(self, username: str, frame: NotificationFrame) -> None:
        await self.deliver_notification(UserAudience(username=username), frame)

    async def deliver_server_notification(self, server_id: UUID, frame: NotificationFrame) -> None:
        await self.deliver_notification(ServerAudience(serverId=server_id), frame)

    async def deliver_notification(self, audience: Audience, frame: NotificationFrame) -> None:
        await AudienceDispatcherFactory.create(audience, self).dispatch(frame)

    async def notification_targets(
        self, audience: Audience, includes: Callable[[NotificationInterests], bool]
    ) -> list[WebSocket]:
        async with self._lock:
            candidates = (
                (
                    self._connections[socket]
                    for socket in self._by_username.get(audience.username, ())
                )
                if isinstance(audience, UserAudience)
                else self._connections.values()
            )
            return [
                connection.socket
                for connection in candidates
                if includes(
                    NotificationInterests(
                        _username_key(connection.username),
                        frozenset(connection.channel_ids),
                        frozenset(connection.watched),
                        connection.watched_server_id,
                    )
                )
            ]

    async def send_notification(self, sockets: list[WebSocket], frame: NotificationFrame) -> None:
        payload = frame.model_dump(by_alias=True, mode="json")
        await self._send([(socket, payload) for socket in sockets])

    async def deliver_deleted(
        self,
        *,
        channel_id: UUID,
        message_id: UUID,
        seq: int,
        change_seq: int | None,
        deleted_at: datetime,
    ) -> None:
        frame = deleted_tombstone_frame(
            message_id=message_id,
            channel_id=channel_id,
            seq=seq,
            change_seq=change_seq,
            deleted_at=deleted_at,
        )
        async with self._lock:
            targets = [
                (connection.socket, frame)
                for connection in self._connections.values()
                if channel_id in connection.channel_ids
            ]
        await self._send(targets)

    async def deliver_reaction(self, reaction: ReactionUpdate) -> None:
        frame = reaction_updated_frame(reaction)
        async with self._lock:
            targets = [
                (connection.socket, frame)
                for connection in self._connections.values()
                if reaction.channel_id in connection.channel_ids
            ]
        await self._send(targets)

    async def _send(self, targets: list[tuple[WebSocket, dict[str, object]]]) -> None:
        for socket, frame in targets:
            try:
                await socket.send_json(frame)
            except Exception:
                # La conexión pudo cerrarse entre el snapshot y el envío.
                await self.remove(socket)
