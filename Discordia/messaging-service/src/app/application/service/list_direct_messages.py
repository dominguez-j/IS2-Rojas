from app.application.errors import (
    ConversationNotFoundError,
    InvalidHistoryQueryError,
    InvalidReadStateError,
)
from app.application.model.dm_conversation import DmConversation, DmConversationSummary
from app.application.model.message import SCOPE_DM, Message, MessagePage
from app.application.port.inbound.direct_messages import (
    ListDirectMessageHistoryCommand,
    MarkConversationReadCommand,
)
from app.application.port.outbound.conversation_read_state_repository import (
    ConversationReadStateRepository,
)
from app.application.port.outbound.dm_conversation_repository import DmConversationRepository
from app.application.port.outbound.message_repository import MessageRepository


class ListConversationsService:
    """Lista las conversaciones del usuario con último mensaje y no leídos."""

    def __init__(
        self,
        conversations: DmConversationRepository,
        repository: MessageRepository,
        read_states: ConversationReadStateRepository,
    ) -> None:
        self._conversations = conversations
        self._repository = repository
        self._read_states = read_states

    async def execute(self, username: str) -> list[DmConversationSummary]:
        normalized = username.strip().lower()
        conversations = await self._conversations.list_for_user(normalized)
        if not conversations:
            return []

        conversation_ids = [conversation.id for conversation in conversations]
        latest = await self._repository.latest_by_scope(SCOPE_DM, conversation_ids)
        read_positions = await self._read_states.find_last_read(normalized, conversation_ids)
        unread = await self._repository.unread_counts_by_scope(
            SCOPE_DM, normalized, conversation_ids, read_positions
        )

        summaries = [
            DmConversationSummary(
                conversation=conversation,
                other_username=conversation.other_participant(normalized),
                last_message=latest.get(conversation.id),
                last_seq=(latest[conversation.id].seq or 0 if conversation.id in latest else 0),
                last_read_seq=read_positions.get(conversation.id, 0),
                unread_count=unread.get(conversation.id, 0),
            )
            for conversation in conversations
        ]
        return sorted(
            summaries,
            key=lambda summary: (summary.last_seq, summary.conversation.created_at),
            reverse=True,
        )


class ListDirectMessageHistoryService:
    """Pagina el historial de una conversación para uno de sus participantes."""

    def __init__(
        self,
        conversations: DmConversationRepository,
        repository: MessageRepository,
        *,
        default_limit: int,
        max_limit: int,
    ) -> None:
        self._conversations = conversations
        self._repository = repository
        self._default_limit = default_limit
        self._max_limit = max_limit

    async def execute(self, command: ListDirectMessageHistoryCommand) -> MessagePage:
        limit = self._validated_limit(command)
        _validate_cursors(command)
        await self._authorized_conversation(command.conversation_id, command.username)

        items = await self._repository.list_by_scope(
            SCOPE_DM,
            command.conversation_id,
            before=command.before,
            after=command.after,
            limit=limit,
        )
        return _to_page(items)

    def _validated_limit(self, command: ListDirectMessageHistoryCommand) -> int:
        limit = self._default_limit if command.limit is None else command.limit
        if limit < 1 or limit > self._max_limit:
            raise InvalidHistoryQueryError(f"El límite debe estar entre 1 y {self._max_limit}")
        return limit

    async def _authorized_conversation(self, conversation_id, username: str) -> DmConversation:
        conversation = await self._conversations.find_by_id(conversation_id)
        if conversation is None or not conversation.includes(username):
            raise ConversationNotFoundError("La conversación no existe")
        return conversation


class MarkConversationReadService:
    """Avanza la posición de lectura de un participante, acotada al último mensaje."""

    def __init__(
        self,
        conversations: DmConversationRepository,
        repository: MessageRepository,
        read_states: ConversationReadStateRepository,
    ) -> None:
        self._conversations = conversations
        self._repository = repository
        self._read_states = read_states

    async def execute(self, command: MarkConversationReadCommand) -> None:
        if command.last_read_seq < 0:
            raise InvalidReadStateError("La posición de lectura no puede ser negativa")

        conversation = await self._conversations.find_by_id(command.conversation_id)
        if conversation is None or not conversation.includes(command.username):
            raise ConversationNotFoundError("La conversación no existe")

        last_seq = await self._repository.last_seq_by_scope(SCOPE_DM, [command.conversation_id])
        clamped = min(command.last_read_seq, last_seq.get(command.conversation_id, 0))
        await self._read_states.advance(
            command.username.strip().lower(), command.conversation_id, clamped
        )


def _validate_cursors(command: ListDirectMessageHistoryCommand) -> None:
    if command.before is not None and command.after is not None:
        raise InvalidHistoryQueryError("No se puede combinar before con after")
    if command.before is not None and command.before < 1:
        raise InvalidHistoryQueryError("before debe ser mayor o igual a 1")
    if command.after is not None and command.after < 0:
        raise InvalidHistoryQueryError("after debe ser mayor o igual a 0")


def _to_page(items: list[Message]) -> MessagePage:
    sequences = [message.seq for message in items if message.seq is not None]
    if not sequences:
        return MessagePage(items=(), next_before=None, next_after=None)
    return MessagePage(
        items=tuple(items),
        next_before=min(sequences),
        next_after=max(sequences),
    )
