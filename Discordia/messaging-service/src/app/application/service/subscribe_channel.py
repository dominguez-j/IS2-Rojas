from collections.abc import Awaitable, Callable

from app.application.errors import ChannelAccessDeniedError
from app.application.model.channel_access import VIEW_CHANNELS_PERMISSION, ChannelAccess
from app.application.model.message import SCOPE_CHANNEL
from app.application.port.inbound.channel_messaging import (
    SubscribeChannelCommand,
    SubscribeChannelResult,
)
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_repository import MessageRepository


class SubscribeChannelService:
    """Autoriza la suscripción en vivo y resuelve el delta de reconexión.

    Si el cliente envía `afterSeq`, se recuperan los mensajes nuevos y los tombstones cuyo `seq`
    quedó dentro del rango perdido. Si además envía `afterChangeSeq`, se incluyen las ediciones
    y borrados de mensajes anteriores al cursor, usando `change_seq` como cursor de cambios.
    Si el delta supera `resync_limit`, se pide resincronizar por REST.
    """

    def __init__(
        self,
        channel_access: ChannelAccessPort,
        repository: MessageRepository,
        *,
        resync_limit: int,
    ) -> None:
        self._channel_access = channel_access
        self._repository = repository
        self._resync_limit = resync_limit

    async def execute(
        self,
        command: SubscribeChannelCommand,
        *,
        on_authorized: Callable[[ChannelAccess], Awaitable[None]] | None = None,
    ) -> SubscribeChannelResult:
        access = await self._channel_access.authorize(command.channel_id, command.username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")

        # El adaptador registra la conexión y crea el binding antes del delta para que no se
        # pierda ningún evento entre la autorización y el snapshot.
        if on_authorized is not None:
            await on_authorized(access)

        if command.after_seq is None:
            return SubscribeChannelResult(access=access)

        if command.after_change_seq is None:
            # Cliente anterior: solo recupera altas y tombstones dentro del rango de `seq`.
            delta = await self._repository.list_by_scope(
                SCOPE_CHANNEL,
                command.channel_id,
                after=command.after_seq,
                limit=self._resync_limit + 1,
                include_deleted=True,
            )
        else:
            delta = await self._repository.list_changes_by_scope(
                SCOPE_CHANNEL,
                command.channel_id,
                after_seq=command.after_seq,
                after_change_seq=command.after_change_seq,
                limit=self._resync_limit + 1,
                include_deleted=True,
            )
        if len(delta) > self._resync_limit:
            return SubscribeChannelResult(access=access, resync_required=True)
        return SubscribeChannelResult(access=access, resynced=True, delta=tuple(delta))
