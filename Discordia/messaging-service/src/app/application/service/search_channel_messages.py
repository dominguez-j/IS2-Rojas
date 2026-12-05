from app.application.errors import InvalidSearchQueryError
from app.application.model.message import SCOPE_CHANNEL, MessageSearchPage
from app.application.port.inbound.channel_messaging import SearchChannelMessagesCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_repository import MessageRepository
from app.application.service.search_parameters import (
    validated_author,
    validated_limit,
    validated_offset,
    validated_query,
)


class SearchChannelMessagesService:
    """Busca mensajes en los canales visibles de un servidor.

    El servidor acota la consulta y los canales salen de los que Server Service reporta como
    visibles para el usuario: no se autoriza canal por canal ni se puede buscar en servidores
    ajenos. El texto es opcional si hay autor, así se puede listar la actividad de una persona.
    """

    def __init__(
        self,
        repository: MessageRepository,
        channel_access: ChannelAccessPort,
        *,
        default_limit: int,
        max_limit: int,
    ) -> None:
        self._repository = repository
        self._channel_access = channel_access
        self._default_limit = default_limit
        self._max_limit = max_limit

    async def execute(self, command: SearchChannelMessagesCommand) -> MessageSearchPage:
        query = validated_query(command.query)
        author = validated_author(command.author)
        limit = validated_limit(command.limit, default=self._default_limit, maximum=self._max_limit)
        offset = validated_offset(command.offset)

        if query is None and author is None:
            raise InvalidSearchQueryError("Indicá un texto o un autor para buscar")

        channels = await self._channel_access.list_visible_channels(command.username)
        channel_ids = [
            channel.channel_id for channel in channels if channel.server_id == command.server_id
        ]
        if not channel_ids:
            return MessageSearchPage(items=(), total=0)

        total = await self._repository.count_by_scope_ids(
            SCOPE_CHANNEL,
            channel_ids,
            query=query,
            author=author,
        )
        items = await self._repository.search_by_scope_ids(
            SCOPE_CHANNEL,
            channel_ids,
            query=query,
            author=author,
            limit=limit,
            offset=offset,
        )
        return MessageSearchPage(items=tuple(items), total=total)
