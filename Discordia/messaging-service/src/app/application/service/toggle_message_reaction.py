from app.application.errors import (
    ChannelAccessDeniedError,
    InvalidReactionError,
    MessageNotFoundError,
)
from app.application.model.channel_access import ADD_REACTIONS_PERMISSION
from app.application.model.message import SCOPE_CHANNEL, ReactionUpdate
from app.application.port.inbound.channel_messaging import ToggleMessageReactionCommand
from app.application.port.outbound.channel_access import ChannelAccessPort
from app.application.port.outbound.message_event_publisher import MessageEventPublisher
from app.application.port.outbound.message_repository import MessageRepository


class ToggleMessageReactionService:
    """Alterna la reacción propia y difunde el resumen actualizado."""

    def __init__(
        self,
        repository: MessageRepository,
        channel_access: ChannelAccessPort,
        publisher: MessageEventPublisher,
    ) -> None:
        self._repository = repository
        self._channel_access = channel_access
        self._publisher = publisher

    async def execute(self, command: ToggleMessageReactionCommand) -> ReactionUpdate:
        emoji = command.emoji.strip()
        if not emoji or len(emoji) > 32:
            raise InvalidReactionError("El emoji debe tener entre 1 y 32 caracteres")

        message = await self._repository.find_by_id(command.message_id)
        if (
            message is None
            or message.is_deleted
            or message.scope_type != SCOPE_CHANNEL
            or message.seq is None
        ):
            raise MessageNotFoundError("El mensaje no existe")

        access = await self._channel_access.authorize(message.scope_id, command.username)
        if not access.grants(ADD_REACTIONS_PERMISSION):
            raise ChannelAccessDeniedError("El usuario no tiene permiso para agregar reacciones")

        reaction = await self._repository.toggle_reaction(
            message.id,
            username=command.username,
            emoji=emoji,
        )
        update = ReactionUpdate(
            message_id=message.id,
            channel_id=message.scope_id,
            message_seq=message.seq,
            emoji=reaction.emoji,
            usernames=reaction.usernames,
        )
        await self._publisher.reaction_updated(update)
        return update
