"""Contenedor de dependencias de los adaptadores web (WebSocket y REST)."""

from dataclasses import dataclass, field
from typing import Protocol

from app.adapter.inbound.web.connection_registry import ConnectionRegistry
from app.adapter.inbound.web.presence_connections import LocalPresenceConnections
from app.adapter.outbound.persistence.attachment_replay_repository import (
    SqlAttachmentReplayRepository,
)
from app.application.port.inbound.channel_messaging import (
    DeleteChannelMessage,
    EditChannelMessage,
    ListChannelHistory,
    ListReadStates,
    ListWatchedChannels,
    MarkChannelRead,
    MarkServerRead,
    PurgeChannelMessages,
    SearchChannelMessages,
    SendChannelMessage,
    SubscribeChannel,
    ToggleMessageReaction,
)
from app.application.port.inbound.direct_messages import (
    DeleteDirectMessage,
    EditDirectMessage,
    ListConversations,
    ListDirectMessageHistory,
    MarkConversationRead,
    SearchDirectMessages,
    SendDirectMessage,
)
from app.application.port.outbound.dm_contacts import DmContacts
from app.application.port.outbound.dm_user_bindings import DmUserBindings
from app.application.port.outbound.message_upload import (
    AttachmentDeletionResults,
    ChannelAttachmentLinks,
    DirectAttachmentAccess,
    UnlinkedAttachmentClosure,
)
from app.application.port.outbound.server_watch import ServerWatchAccess
from app.application.service.check_linked_message_upload import CheckLinkedMessageUploadService
from app.application.service.confirm_message_attachment import ConfirmMessageAttachmentService
from app.application.service.investigation_activity import InvestigationActivityService
from app.application.service.prepare_message_upload import PrepareMessageUploadService
from app.application.service.presence import PresenceService
from app.core.security import AccessTokenVerifier


@dataclass(frozen=True, slots=True)
class MessagingDependencies:
    registry: ConnectionRegistry
    send_channel_message: SendChannelMessage
    edit_channel_message: EditChannelMessage
    delete_channel_message: DeleteChannelMessage
    subscribe_channel: SubscribeChannel
    list_channel_history: ListChannelHistory
    search_channel_messages: SearchChannelMessages
    list_read_states: ListReadStates
    mark_channel_read: MarkChannelRead
    mark_server_read: MarkServerRead
    list_watched_channels: ListWatchedChannels
    purge_channel_messages: PurgeChannelMessages
    dm_user_bindings: DmUserBindings
    send_direct_message: SendDirectMessage
    edit_direct_message: EditDirectMessage
    delete_direct_message: DeleteDirectMessage
    list_conversations: ListConversations
    list_direct_message_history: ListDirectMessageHistory
    search_direct_messages: SearchDirectMessages
    mark_conversation_read: MarkConversationRead
    toggle_message_reaction: ToggleMessageReaction
    token_verifier: AccessTokenVerifier
    investigation_activity: InvestigationActivityService
    server_watch_access: ServerWatchAccess | None = None
    prepare_message_upload: PrepareMessageUploadService | None = None
    check_linked_message_upload: CheckLinkedMessageUploadService | None = None
    channel_attachment_links: ChannelAttachmentLinks | None = None
    direct_attachment_access: DirectAttachmentAccess | None = None
    attachment_closure: UnlinkedAttachmentClosure | None = None
    confirm_message_attachment: ConfirmMessageAttachmentService | None = None
    attachment_replays: SqlAttachmentReplayRepository | None = None
    attachment_deletion_results: AttachmentDeletionResults | None = None
    presence: PresenceService | None = None
    dm_contacts: DmContacts | None = None
    presence_connections: LocalPresenceConnections = field(default_factory=LocalPresenceConnections)


class DependenciesProvider(Protocol):
    def __call__(self) -> MessagingDependencies: ...
