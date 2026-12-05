from app.application.errors import ChannelAccessDeniedError, InvalidReadStateError
from app.application.model.channel_access import VIEW_CHANNELS_PERMISSION
from app.application.model.message import SCOPE_CHANNEL
from app.application.model.read_state import ChannelReadState, VisibleChannel
from app.application.port.inbound.channel_messaging import (
    MarkChannelReadCommand,
    MarkServerReadCommand,
)
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_repository import MessageRepository
from app.application.port.outbound.read_state_repository import ReadStateRepository


class ListReadStatesService:
    """Cruza los canales que el usuario ve con su último mensaje y su posición de lectura."""

    def __init__(
        self,
        channel_access: ChannelAccessPort,
        messages: MessageRepository,
        read_states: ReadStateRepository,
    ) -> None:
        self._channel_access = channel_access
        self._messages = messages
        self._read_states = read_states

    async def execute(self, username: str) -> list[ChannelReadState]:
        channels = await self._channel_access.list_visible_channels(username)
        if not channels:
            return []

        channel_ids = [channel.channel_id for channel in channels]
        last_seqs = await self._messages.last_seq_by_scope(
            SCOPE_CHANNEL, channel_ids, exclude_author=username
        )
        last_reads = await self._read_states.find_last_read(username, channel_ids)
        read_positions = {channel_id: last_reads.get(channel_id, 0) for channel_id in channel_ids}
        mention_counts = await self._messages.unread_mention_counts(username, read_positions)
        return [
            ChannelReadState(
                channel_id=channel.channel_id,
                server_id=channel.server_id,
                last_seq=last_seqs.get(channel.channel_id, 0),
                last_read_seq=read_positions[channel.channel_id],
                mention_count=mention_counts.get(channel.channel_id, 0),
            )
            for channel in channels
        ]


class MarkChannelReadService:
    """Autoriza `view_channels` y avanza la posición de lectura del usuario en el canal."""

    def __init__(
        self,
        channel_access: ChannelAccessPort,
        messages: MessageRepository,
        read_states: ReadStateRepository,
    ) -> None:
        self._channel_access = channel_access
        self._messages = messages
        self._read_states = read_states

    async def execute(self, command: MarkChannelReadCommand) -> None:
        if command.last_read_seq < 0:
            raise InvalidReadStateError("lastReadSeq debe ser mayor o igual a 0")

        access = await self._channel_access.authorize(command.channel_id, command.username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")

        # Se acota al último mensaje existente: un `seq` del futuro dejaría como leídos
        # mensajes que todavía nadie envió.
        last_seqs = await self._messages.last_seq_by_scope(SCOPE_CHANNEL, [command.channel_id])
        last_read_seq = min(command.last_read_seq, last_seqs.get(command.channel_id, 0))
        await self._read_states.advance(command.username, command.channel_id, last_read_seq)


class MarkServerReadService:
    """Avanza la posición de lectura hasta el último mensaje en cada canal visible del servidor.

    Los canales salen de los que el usuario ve, así que no hace falta autorizar uno por uno: un
    servidor ajeno o sin canales visibles no marca nada.
    """

    def __init__(
        self,
        channel_access: ChannelAccessPort,
        messages: MessageRepository,
        read_states: ReadStateRepository,
    ) -> None:
        self._channel_access = channel_access
        self._messages = messages
        self._read_states = read_states

    async def execute(self, command: MarkServerReadCommand) -> None:
        channels = await self._channel_access.list_visible_channels(command.username)
        channel_ids = [
            channel.channel_id for channel in channels if channel.server_id == command.server_id
        ]
        if not channel_ids:
            return
        last_seqs = await self._messages.last_seq_by_scope(SCOPE_CHANNEL, channel_ids)
        await self._read_states.advance_many(command.username, last_seqs)


class ListWatchedChannelsService:
    """Canales de los que una conexión WebSocket recibe `channel.activity`."""

    def __init__(self, channel_access: ChannelAccessPort) -> None:
        self._channel_access = channel_access

    async def execute(self, username: str) -> list[VisibleChannel]:
        return await self._channel_access.list_visible_channels(username)
