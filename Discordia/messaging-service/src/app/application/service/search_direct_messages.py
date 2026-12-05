"""Búsqueda REST de mensajes dentro de una conversación directa."""

from app.application.errors import (
    ConversationNotFoundError,
    InvalidSearchQueryError,
)
from app.application.model.message import SCOPE_DM, MessageSearchPage
from app.application.port.inbound.direct_messages import SearchDirectMessagesCommand
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.message_repository import MessageRepository
from app.application.service.search_parameters import (
    validated_author,
    validated_limit,
    validated_offset,
    validated_query,
)


class SearchDirectMessagesService:
    """Busca mensajes dentro de una conversación de la que el usuario participa."""

    def __init__(
        self,
        repository: MessageRepository,
        conversations: DmConversationRepository,
        *,
        default_limit: int,
        max_limit: int,
    ) -> None:
        self._repository = repository
        self._conversations = conversations
        self._default_limit = default_limit
        self._max_limit = max_limit

    async def execute(self, command: SearchDirectMessagesCommand) -> MessageSearchPage:
        query = validated_query(command.query)
        author = validated_author(command.author)
        limit = validated_limit(command.limit, default=self._default_limit, maximum=self._max_limit)
        offset = validated_offset(command.offset)

        if query is None and author is None:
            raise InvalidSearchQueryError("Indicá un texto o un autor para buscar")

        conversation = await self._conversations.find_by_id(command.conversation_id)
        if conversation is None or not conversation.includes(command.username):
            raise ConversationNotFoundError("La conversación no existe")

        total = await self._repository.count_by_scope_ids(
            SCOPE_DM,
            [conversation.id],
            query=query,
            author=author,
        )
        items = await self._repository.search_by_scope_ids(
            SCOPE_DM,
            [conversation.id],
            query=query,
            author=author,
            limit=limit,
            offset=offset,
        )
        return MessageSearchPage(items=tuple(items), total=total)
