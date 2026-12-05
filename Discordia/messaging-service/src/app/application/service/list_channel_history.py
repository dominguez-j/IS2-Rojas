from app.application.errors import ChannelAccessDeniedError, InvalidHistoryQueryError
from app.application.model.channel_access import VIEW_CHANNELS_PERMISSION
from app.application.model.message import SCOPE_CHANNEL, Message, MessagePage
from app.application.port.inbound.channel_messaging import ListChannelHistoryCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_repository import MessageRepository


class ListChannelHistoryService:
    """Valida la consulta, autoriza `view_channels` y pagina el historial del canal."""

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

    async def execute(self, command: ListChannelHistoryCommand) -> MessagePage:
        limit = self._validated_limit(command)
        self._validate_cursors(command)

        access = await self._channel_access.authorize(command.channel_id, command.username)
        if not access.grants(VIEW_CHANNELS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para ver este canal")

        items = await self._repository.list_by_scope(
            SCOPE_CHANNEL,
            command.channel_id,
            before=command.before,
            after=command.after,
            limit=limit,
        )
        return _to_page(items)

    def _validated_limit(self, command: ListChannelHistoryCommand) -> int:
        limit = self._default_limit if command.limit is None else command.limit
        if limit < 1 or limit > self._max_limit:
            raise InvalidHistoryQueryError(f"El límite debe estar entre 1 y {self._max_limit}")
        return limit

    @staticmethod
    def _validate_cursors(command: ListChannelHistoryCommand) -> None:
        if command.before is not None and command.after is not None:
            raise InvalidHistoryQueryError("No se puede combinar before con after")
        if command.before is not None and command.before < 1:
            raise InvalidHistoryQueryError("before debe ser mayor o igual a 1")
        if command.after is not None and command.after < 0:
            raise InvalidHistoryQueryError("after debe ser mayor o igual a 0")


def _to_page(items: list[Message]) -> MessagePage:
    """Los cursores de la página son el menor y el mayor `seq` devueltos."""
    sequences = [message.seq for message in items if message.seq is not None]
    if not sequences:
        return MessagePage(items=(), next_before=None, next_after=None)
    return MessagePage(
        items=tuple(items),
        next_before=min(sequences),
        next_after=max(sequences),
    )
