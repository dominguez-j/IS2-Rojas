"""Helpers y dobles de prueba compartidos por la suite de mensajería."""

from collections.abc import Collection, Mapping
from dataclasses import replace
from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from jose import jwt

from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.inbound.web.dependencies import MessagingDependencies
from app.application.errors import ChannelNotFoundError
from app.application.model.channel_access import ChannelAccess
from app.application.model.dm_conversation import (
    DmConversation,
    canonical_pair,
    conversation_id_for,
)
from app.application.model.mentions import MentionDirectory, MentionToken
from app.application.model.message import (
    SCOPE_CHANNEL,
    SCOPE_DM,
    Message,
    MessageReaction,
    ReactionUpdate,
)
from app.application.model.read_state import VisibleChannel
from app.application.port.outbound.channel_bindings import BindingReason
from app.application.port.outbound.dm_policy import DmPolicyResult
from app.application.service.delete_channel_message import DeleteChannelMessageService
from app.application.service.delete_direct_message import DeleteDirectMessageService
from app.application.service.edit_channel_message import EditChannelMessageService
from app.application.service.edit_direct_message import EditDirectMessageService
from app.application.service.investigation_activity import InvestigationActivityService
from app.application.service.list_channel_history import ListChannelHistoryService
from app.application.service.list_direct_messages import (
    ListConversationsService,
    ListDirectMessageHistoryService,
    MarkConversationReadService,
)
from app.application.service.purge_channel_messages import PurgeChannelMessagesService
from app.application.service.read_states import (
    ListReadStatesService,
    ListWatchedChannelsService,
    MarkChannelReadService,
    MarkServerReadService,
)
from app.application.service.search_channel_messages import SearchChannelMessagesService
from app.application.service.search_direct_messages import SearchDirectMessagesService
from app.application.service.send_channel_message import SendChannelMessageService
from app.application.service.send_direct_message import SendDirectMessageService
from app.application.service.subscribe_channel import SubscribeChannelService
from app.application.service.toggle_message_reaction import ToggleMessageReactionService
from app.core.security import AccessTokenVerifier

TEST_JWT_SECRET = "test-jwt-secret-change-me-32bytes-0001"
TEST_JWT_ISSUER = "https://gateway.test"


def access_token(
    username: str = "lucia",
    *,
    secret: str = TEST_JWT_SECRET,
    issuer: str = TEST_JWT_ISSUER,
    expires_in: int = 900,
    roles: list[str] | None = None,
) -> str:
    now = datetime.now(UTC)
    return jwt.encode(
        {
            "sub": username,
            "iss": issuer,
            "iat": now,
            "exp": now + timedelta(seconds=expires_in),
            "sid": str(uuid4()),
            "roles": roles or [],
        },
        secret,
        algorithm="HS256",
    )


def channel_access(
    *,
    channel_id: UUID | None = None,
    server_id: UUID | None = None,
    channel_type: str = "TEXT",
    permissions: frozenset[str] = frozenset({"view_channels", "send_messages"}),
    blocked_words: frozenset[str] = frozenset(),
) -> ChannelAccess:
    return ChannelAccess(
        channel_id=channel_id or uuid4(),
        server_id=server_id or uuid4(),
        type=channel_type,
        permissions=permissions,
        blocked_words=blocked_words,
    )


def stored_message(
    *,
    seq: int,
    channel_id: UUID,
    author: str = "lucia",
    content: str = "hola",
    deleted_at: datetime | None = None,
    mentions: tuple[MentionToken, ...] = (),
    mention_recipients: tuple[str, ...] = (),
    change_seq: int | None = None,
) -> Message:
    """Mensaje ya persistido, para poblar el repositorio falso del historial."""
    return Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=channel_id,
        author_username=author,
        content=content,
        created_at=datetime.now(UTC),
        seq=seq,
        change_seq=change_seq if change_seq is not None else seq,
        deleted_at=deleted_at,
        deleted_by=author if deleted_at else None,
        nonce=uuid4(),
        mentions=mentions,
        mention_recipients=mention_recipients,
    )


def mention_directory(
    *,
    members: Mapping[str, tuple[str, ...]] | None = None,
    roles: tuple[str, ...] = (),
    can_mention_everyone: bool = False,
) -> MentionDirectory:
    return MentionDirectory(
        members=members or {},
        roles=roles,
        can_mention_everyone=can_mention_everyone,
    )


class FakeMentionDirectory:
    """Directorio de menciones controlado por el test."""

    def __init__(self, directory: MentionDirectory | Exception | None = None) -> None:
        self._directory = directory or mention_directory()
        self.calls: list[tuple[UUID, str]] = []

    async def mention_targets(self, channel_id: UUID, username: str) -> MentionDirectory:
        self.calls.append((channel_id, username))
        if isinstance(self._directory, Exception):
            raise self._directory
        return self._directory


def stored_dm_message(
    *,
    seq: int,
    conversation_id: UUID,
    author: str = "lucia",
    content: str = "hola",
    deleted_at: datetime | None = None,
) -> Message:
    """DM ya persistido, para poblar el repositorio falso del historial."""
    return Message(
        id=uuid4(),
        scope_type=SCOPE_DM,
        scope_id=conversation_id,
        author_username=author,
        content=content,
        created_at=datetime.now(UTC),
        seq=seq,
        change_seq=seq,
        deleted_at=deleted_at,
        deleted_by=author if deleted_at else None,
        nonce=uuid4(),
    )


class FakeMessageRepository:
    def __init__(self) -> None:
        self.saved: list[Message] = []
        self._by_nonce: dict[tuple[str, UUID], Message] = {}
        self._sequence = 0
        self._change_sequence = 0
        self._reactions: dict[tuple[UUID, str], set[str]] = {}
        self._deleted_scopes: set[tuple[str, UUID]] = set()

    def seed(self, *messages: Message) -> None:
        self.saved.extend(messages)
        self._sequence = max(
            self._sequence,
            max((message.seq or 0 for message in messages), default=0),
        )
        self._change_sequence = max(
            self._change_sequence,
            max((message.change_seq or 0 for message in messages), default=0),
        )

    async def save(self, message: Message) -> Message:
        self._sequence += 1
        self._change_sequence += 1
        saved = replace(
            message,
            seq=self._sequence,
            change_seq=self._change_sequence,
        )
        self.saved.append(saved)
        self._by_nonce[(saved.author_username, saved.nonce)] = saved
        return saved

    async def save_if_absent(self, message: Message) -> tuple[Message, bool]:
        existing = self._by_nonce.get((message.author_username, message.nonce))
        if existing is not None:
            return existing, False
        saved = await self.save(message)
        return saved, True

    async def save_channel_message_if_absent(self, message: Message) -> tuple[Message, bool]:
        if (message.scope_type, message.scope_id) in self._deleted_scopes:
            raise ChannelNotFoundError("El canal ya no existe")
        return await self.save_if_absent(message)

    async def find_by_author_and_nonce(
        self,
        author_username: str,
        nonce: UUID,
    ) -> Message | None:
        return self._by_nonce.get((author_username, nonce))

    async def find_by_id(self, message_id: UUID) -> Message | None:
        return next((message for message in self.saved if message.id == message_id), None)

    async def update_content(
        self,
        message_id: UUID,
        *,
        content: str,
        edited_at: datetime,
        mentions: tuple[MentionToken, ...] = (),
        mention_recipients: tuple[str, ...] = (),
    ) -> Message | None:
        for index, message in enumerate(self.saved):
            if message.id != message_id:
                continue
            self._change_sequence += 1
            edited = replace(
                message,
                content=content,
                edited_at=edited_at,
                change_seq=self._change_sequence,
                mentions=mentions,
                mention_recipients=mention_recipients,
            )
            self.saved[index] = edited
            if edited.nonce is not None:
                self._by_nonce[(edited.author_username, edited.nonce)] = edited
            return edited
        return None

    async def mark_deleted(
        self,
        message_id: UUID,
        *,
        deleted_by: str,
        deleted_at: datetime,
    ) -> Message | None:
        for index, message in enumerate(self.saved):
            if message.id != message_id:
                continue
            self._change_sequence += 1
            deleted = replace(
                message,
                deleted_at=deleted_at,
                deleted_by=deleted_by,
                change_seq=self._change_sequence,
            )
            self.saved[index] = deleted
            if deleted.nonce is not None:
                self._by_nonce[(deleted.author_username, deleted.nonce)] = deleted
            return deleted
        return None

    async def list_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        before: int | None = None,
        after: int | None = None,
        limit: int,
        include_deleted: bool = False,
    ) -> list[Message]:
        messages = [
            message
            for message in self.saved
            if message.scope_type == scope_type
            and message.scope_id == scope_id
            and (include_deleted or not message.is_deleted)
        ]
        if before is not None:
            return [message for message in messages if message.seq < before][-limit:]
        if after is not None:
            return [message for message in messages if message.seq > after][:limit]
        return messages[-limit:]

    async def list_changes_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        after_seq: int,
        after_change_seq: int,
        limit: int,
        include_deleted: bool = True,
    ) -> list[Message]:
        messages = [
            message
            for message in self.saved
            if message.scope_type == scope_type
            and message.scope_id == scope_id
            and (include_deleted or not message.is_deleted)
            and ((message.seq or 0) > after_seq or (message.change_seq or 0) > after_change_seq)
        ]
        messages.sort(key=lambda message: message.change_seq or 0)
        return messages[:limit]

    def _search_matches(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
    ) -> list[Message]:
        matches = [
            message
            for message in self.saved
            if message.scope_type == scope_type
            and message.scope_id in scope_ids
            and not message.is_deleted
            and (not query or query.lower() in message.content.lower())
            and (not author or message.author_username == author)
        ]
        matches.sort(key=lambda message: message.seq or 0, reverse=True)
        return matches

    async def search_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
        limit: int,
        offset: int = 0,
    ) -> list[Message]:
        return self._search_matches(
            scope_type,
            scope_ids,
            query=query,
            author=author,
        )[offset : offset + limit]

    async def count_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
    ) -> int:
        return len(
            self._search_matches(
                scope_type,
                scope_ids,
                query=query,
                author=author,
            )
        )

    async def latest_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
    ) -> dict[UUID, Message]:
        latest: dict[UUID, Message] = {}
        for message in self.saved:
            if (
                message.scope_type == scope_type
                and message.scope_id in scope_ids
                and not message.is_deleted
            ):
                current = latest.get(message.scope_id)
                if current is None or (message.seq or 0) > (current.seq or 0):
                    latest[message.scope_id] = message
        return latest

    async def unread_counts_by_scope(
        self,
        scope_type: str,
        username: str,
        scope_ids: Collection[UUID],
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        counts: dict[UUID, int] = {}
        for message in self.saved:
            if (
                message.scope_type == scope_type
                and message.scope_id in scope_ids
                and message.author_username != username
                and not message.is_deleted
                and (message.seq or 0) > read_positions.get(message.scope_id, 0)
            ):
                counts[message.scope_id] = counts.get(message.scope_id, 0) + 1
        return counts

    async def last_seq_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        exclude_author: str | None = None,
    ) -> dict[UUID, int]:
        last: dict[UUID, int] = {}
        for message in self.saved:
            if (
                message.scope_type == scope_type
                and message.scope_id in scope_ids
                and not message.is_deleted
                and message.author_username != exclude_author
                and message.seq is not None
            ):
                last[message.scope_id] = max(last.get(message.scope_id, 0), message.seq)
        return last

    async def unread_mention_counts(
        self,
        username: str,
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        counts: dict[UUID, int] = {}
        for message in self.saved:
            if (
                message.scope_type == SCOPE_CHANNEL
                and message.scope_id in read_positions
                and not message.is_deleted
                and username in message.mention_recipients
                and (message.seq or 0) > read_positions.get(message.scope_id, 0)
            ):
                counts[message.scope_id] = counts.get(message.scope_id, 0) + 1
        return counts

    async def mark_scope_deleted_and_purge(self, scope_type: str, scope_id: UUID) -> int:
        self._deleted_scopes.add((scope_type, scope_id))
        removed = [
            message
            for message in self.saved
            if message.scope_type == scope_type and message.scope_id == scope_id
        ]
        self.saved = [
            message
            for message in self.saved
            if message.scope_type != scope_type or message.scope_id != scope_id
        ]
        for message in removed:
            self._by_nonce.pop((message.author_username, message.nonce), None)
        return len(removed)

    async def investigation_activity(
        self,
        *,
        username: str | None,
        channel_ids: Collection[UUID],
        limit: int,
    ) -> tuple[int, list[Message]]:
        matches = [
            message
            for message in self.saved
            if message.scope_type == SCOPE_CHANNEL
            and not message.is_deleted
            and (username is None or message.author_username == username)
            and (not channel_ids or message.scope_id in channel_ids)
        ]
        matches.sort(key=lambda message: message.seq or 0, reverse=True)
        return len(matches), matches[:limit]

    async def toggle_reaction(
        self,
        message_id: UUID,
        *,
        username: str,
        emoji: str,
    ) -> MessageReaction:
        usernames = self._reactions.setdefault((message_id, emoji), set())
        if username in usernames:
            usernames.remove(username)
        else:
            usernames.add(username)
        return MessageReaction(emoji=emoji, usernames=tuple(sorted(usernames)))


class FakeChannelAccess:
    def __init__(
        self,
        access: ChannelAccess | Exception,
        *,
        visible: list[VisibleChannel] | Exception | None = None,
    ) -> None:
        self._access = access
        self._visible = visible if visible is not None else []
        self.calls: list[tuple[UUID, str]] = []
        self.visible_calls: list[str] = []

    async def list_visible_channels(self, username: str) -> list[VisibleChannel]:
        self.visible_calls.append(username)
        if isinstance(self._visible, Exception):
            raise self._visible
        return list(self._visible)

    async def authorize(self, channel_id: UUID, username: str) -> ChannelAccess:
        self.calls.append((channel_id, username))
        if isinstance(self._access, Exception):
            raise self._access
        if self._access.channel_id != channel_id:
            return replace(self._access, channel_id=channel_id)
        return self._access


class FakeChannelBindings:
    """Registra los intereses locales sin hablar con RabbitMQ."""

    def __init__(self, *, fail_acquire: Exception | None = None) -> None:
        self.acquired: list[tuple[UUID, BindingReason]] = []
        self.released: list[tuple[UUID, BindingReason]] = []
        self.fail_acquire = fail_acquire

    async def acquire(self, channel_id: UUID, *, reason: BindingReason) -> None:
        if self.fail_acquire is not None:
            raise self.fail_acquire
        self.acquired.append((channel_id, reason))

    async def release(self, channel_id: UUID, *, reason: BindingReason) -> None:
        self.released.append((channel_id, reason))


class FakeDmUserBindings:
    """Registra los bindings de DM locales sin hablar con RabbitMQ."""

    def __init__(self, *, fail_acquire: Exception | None = None) -> None:
        self.acquired: list[str] = []
        self.released: list[str] = []
        self.fail_acquire = fail_acquire

    async def acquire(self, username: str) -> None:
        if self.fail_acquire is not None:
            raise self.fail_acquire
        self.acquired.append(username)

    async def release(self, username: str) -> None:
        self.released.append(username)


class RecordingPublisher:
    def __init__(self) -> None:
        self.published: list[Message] = []
        self.mentions: list[tuple[Message, tuple[str, ...], UUID]] = []
        self.dm_published: list[tuple[Message, tuple[str, str]]] = []
        self.dm_updated: list[tuple[Message, tuple[str, str]]] = []
        self.dm_deleted: list[tuple[Message, tuple[str, str]]] = []
        self.updated: list[Message] = []
        self.deleted: list[Message] = []
        self.reactions: list[ReactionUpdate] = []

    async def message_created(self, message: Message) -> None:
        self.published.append(message)

    async def mentions_created(
        self,
        message: Message,
        recipients: Collection[str],
        *,
        server_id: UUID,
    ) -> None:
        self.mentions.append((message, tuple(recipients), server_id))

    async def dm_message_created(self, message: Message, participants: tuple[str, str]) -> None:
        self.dm_published.append((message, participants))

    async def dm_message_updated(self, message: Message, participants: tuple[str, str]) -> None:
        self.dm_updated.append((message, participants))

    async def dm_message_deleted(self, message: Message, participants: tuple[str, str]) -> None:
        self.dm_deleted.append((message, participants))

    async def message_updated(self, message: Message) -> None:
        self.updated.append(message)

    async def message_deleted(self, message: Message) -> None:
        self.deleted.append(message)

    async def reaction_updated(self, reaction: ReactionUpdate) -> None:
        self.reactions.append(reaction)


class RecordingModerationAuditPublisher:
    def __init__(self) -> None:
        self.deleted: list[tuple[Message, UUID]] = []

    async def message_deleted(self, message: Message, *, server_id: UUID) -> None:
        self.deleted.append((message, server_id))


class RegistryPublisher:
    """Publisher de prueba: entrega directo al registro local, sin broker."""

    def __init__(self, registry: ConnectionRegistry) -> None:
        self._registry = registry

    async def message_created(self, message: Message) -> None:
        await self._registry.deliver(message)

    async def mentions_created(
        self,
        message: Message,
        recipients: Collection[str],
        *,
        server_id: UUID,
    ) -> None:
        for recipient in recipients:
            await self._registry.deliver_mention(message, recipient, server_id)

    async def dm_message_created(self, message: Message, participants: tuple[str, str]) -> None:
        for participant in participants:
            await self._registry.deliver_dm(message, participant)

    async def dm_message_updated(self, message: Message, participants: tuple[str, str]) -> None:
        for participant in participants:
            await self._registry.deliver_dm_updated(message, participant)

    async def dm_message_deleted(self, message: Message, participants: tuple[str, str]) -> None:
        if message.seq is None or message.deleted_at is None:
            return
        for participant in participants:
            await self._registry.deliver_dm_deleted(
                conversation_id=message.scope_id,
                message_id=message.id,
                seq=message.seq,
                deleted_at=message.deleted_at,
                target_username=participant,
            )

    async def message_updated(self, message: Message) -> None:
        await self._registry.deliver_updated(message)

    async def message_deleted(self, message: Message) -> None:
        if message.seq is None or message.deleted_at is None:
            return
        await self._registry.deliver_deleted(
            channel_id=message.scope_id,
            message_id=message.id,
            seq=message.seq,
            change_seq=message.change_seq,
            deleted_at=message.deleted_at,
        )

    async def reaction_updated(self, reaction: ReactionUpdate) -> None:
        await self._registry.deliver_reaction(reaction)


class FakeDmConversationRepository:
    def __init__(self) -> None:
        self.conversations: dict[UUID, DmConversation] = {}

    def seed(self, first: str, second: str) -> DmConversation:
        low, high = canonical_pair(first, second)
        conversation = DmConversation(
            id=conversation_id_for(low, high),
            user_low=low,
            user_high=high,
            created_at=datetime.now(UTC),
        )
        self.conversations[conversation.id] = conversation
        return conversation

    async def get_or_create(
        self,
        first_username: str,
        second_username: str,
        *,
        created_at: datetime,
    ) -> DmConversation:
        low, high = canonical_pair(first_username, second_username)
        conversation_id = conversation_id_for(low, high)
        conversation = self.conversations.get(conversation_id)
        if conversation is None:
            conversation = DmConversation(
                id=conversation_id,
                user_low=low,
                user_high=high,
                created_at=created_at,
            )
            self.conversations[conversation_id] = conversation
        return conversation

    async def find_by_id(self, conversation_id: UUID) -> DmConversation | None:
        return self.conversations.get(conversation_id)

    async def list_for_user(self, username: str) -> list[DmConversation]:
        return [
            conversation
            for conversation in self.conversations.values()
            if conversation.includes(username)
        ]


class FakeDmPolicy:
    def __init__(
        self,
        *,
        exists: bool = True,
        blocked: bool = False,
        error: Exception | None = None,
    ) -> None:
        self._exists = exists
        self._blocked = blocked
        self._error = error
        self.calls: list[tuple[str, str]] = []

    async def check(self, sender_username: str, recipient_username: str) -> DmPolicyResult:
        self.calls.append((sender_username, recipient_username))
        if self._error is not None:
            raise self._error
        return DmPolicyResult(
            recipient_exists=self._exists,
            blocked=self._blocked,
        )


class FakeConversationReadStateRepository:
    def __init__(self) -> None:
        self.positions: dict[tuple[str, UUID], int] = {}

    async def find_last_read(
        self, username: str, conversation_ids: Collection[UUID]
    ) -> dict[UUID, int]:
        return {
            conversation_id: seq
            for (owner, conversation_id), seq in self.positions.items()
            if owner == username and conversation_id in conversation_ids
        }

    async def advance(self, username: str, conversation_id: UUID, last_read_seq: int) -> None:
        key = (username, conversation_id)
        self.positions[key] = max(self.positions.get(key, 0), last_read_seq)


class FakeReadStateRepository:
    def __init__(self) -> None:
        self.positions: dict[tuple[str, UUID], int] = {}

    async def find_last_read(self, username: str, channel_ids: Collection[UUID]) -> dict[UUID, int]:
        return {
            channel_id: seq
            for (owner, channel_id), seq in self.positions.items()
            if owner == username and channel_id in channel_ids
        }

    async def advance(self, username: str, channel_id: UUID, last_read_seq: int) -> None:
        key = (username, channel_id)
        self.positions[key] = max(self.positions.get(key, 0), last_read_seq)

    async def advance_many(self, username: str, positions: Mapping[UUID, int]) -> None:
        for channel_id, last_read_seq in positions.items():
            await self.advance(username, channel_id, last_read_seq)


def messaging_dependencies(
    repository: FakeMessageRepository,
    access: FakeChannelAccess,
    *,
    read_states: FakeReadStateRepository | None = None,
    resync_limit: int = 200,
    bindings: FakeChannelBindings | None = None,
    dm_bindings: FakeDmUserBindings | None = None,
    conversations: FakeDmConversationRepository | None = None,
    conversation_read_states: FakeConversationReadStateRepository | None = None,
    dm_policy: FakeDmPolicy | None = None,
    mention_directory: FakeMentionDirectory | None = None,
) -> MessagingDependencies:
    """Dependencias reales de aplicación sobre dobles de infraestructura, sin broker."""
    bindings = bindings or FakeChannelBindings()
    dm_bindings = dm_bindings or FakeDmUserBindings()
    mention_directory = mention_directory or FakeMentionDirectory()
    conversations = conversations or FakeDmConversationRepository()
    conversation_read_states = conversation_read_states or FakeConversationReadStateRepository()
    dm_policy = dm_policy or FakeDmPolicy()
    registry = ConnectionRegistry(max_subscriptions=10, bindings=bindings)
    read_states = read_states or FakeReadStateRepository()
    return MessagingDependencies(
        registry=registry,
        send_channel_message=SendChannelMessageService(
            repository,
            access,
            mention_directory,
            RegistryPublisher(registry),
            max_length=2000,
        ),
        edit_channel_message=EditChannelMessageService(
            repository,
            access,
            mention_directory,
            RegistryPublisher(registry),
            max_length=2000,
        ),
        delete_channel_message=DeleteChannelMessageService(
            repository,
            access,
            RegistryPublisher(registry),
        ),
        subscribe_channel=SubscribeChannelService(access, repository, resync_limit=resync_limit),
        list_channel_history=ListChannelHistoryService(
            repository, access, default_limit=50, max_limit=100
        ),
        search_channel_messages=SearchChannelMessagesService(
            repository, access, default_limit=20, max_limit=50
        ),
        list_read_states=ListReadStatesService(access, repository, read_states),
        mark_channel_read=MarkChannelReadService(access, repository, read_states),
        mark_server_read=MarkServerReadService(access, repository, read_states),
        list_watched_channels=ListWatchedChannelsService(access),
        purge_channel_messages=PurgeChannelMessagesService(repository),
        dm_user_bindings=dm_bindings,
        send_direct_message=SendDirectMessageService(
            repository,
            conversations,
            dm_policy,
            RegistryPublisher(registry),
            max_length=2000,
        ),
        edit_direct_message=EditDirectMessageService(
            repository,
            conversations,
            RegistryPublisher(registry),
            max_length=2000,
        ),
        delete_direct_message=DeleteDirectMessageService(
            repository,
            conversations,
            RegistryPublisher(registry),
        ),
        list_conversations=ListConversationsService(
            conversations,
            repository,
            conversation_read_states,
        ),
        list_direct_message_history=ListDirectMessageHistoryService(
            conversations,
            repository,
            default_limit=50,
            max_limit=100,
        ),
        search_direct_messages=SearchDirectMessagesService(
            repository,
            conversations,
            default_limit=20,
            max_limit=50,
        ),
        mark_conversation_read=MarkConversationReadService(
            conversations,
            repository,
            conversation_read_states,
        ),
        toggle_message_reaction=ToggleMessageReactionService(
            repository,
            access,
            RegistryPublisher(registry),
        ),
        token_verifier=AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER),
        investigation_activity=InvestigationActivityService(repository),
    )
