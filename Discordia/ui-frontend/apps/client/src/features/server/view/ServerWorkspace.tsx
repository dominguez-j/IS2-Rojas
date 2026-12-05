import type {DownloadAttachment} from '../../../shared/attachments/MessageAttachmentLink';
import type {AttachmentTransferControls} from '../../../shared/attachments/useAttachmentTransfers';
import type {ListWindow} from '../../../shared/components/WindowedScroll';
import type {DirectoryChannel, DirectoryMeta} from '../model/ChannelDirectory';
import type {
  WindowSnapshot,
  WindowDirection,
} from '../../../shared/cache/SlidingWindow';
import {useMemo, useState} from 'react';
import {StyleSheet, View} from 'react-native';

import type {CompactPane} from '../../../shared/hooks/useHomeLayout';
import type {CategoryDropPosition} from '../model/ChannelLayout';
import type {
  Channel,
  ChatMessage,
  MemberGroups,
  MessageAuthor,
  MessageSearchPage,
  ServerDetail,
} from '../model/ServerModel';
import {
  CONNECT_PERMISSION,
  MENTION_EVERYONE_PERMISSION,
  SEND_MESSAGES_PERMISSION,
  flattenMemberGroups,
  grantsPermission,
} from '../model/ServerModel';
import {buildMentionCandidates} from '../model/MentionCandidates';
import {ChannelHeader} from './ChannelHeader';
import {ChannelSidebar} from './ChannelSidebar';
import {MemberSidebar} from './MemberSidebar';
import {MessageInput} from './MessageInput';
import {MessageSearchModal} from './MessageSearchModal';
import {MessageList} from './MessageList';
import {VoiceChannelPanel} from './VoiceChannelPanel';
import type {ServerEmoji} from '../../serverEmojis/model/ServerEmojiModel';
import {toEmojiOptions} from '../../serverEmojis/model/ServerEmojiModel';

const NO_EMOJIS: readonly ServerEmoji[] = [];

type ServerWorkspaceProps = {
  isCompact: boolean;
  compactPane: CompactPane;
  activeServerId: string | null;
  serverDetail: ServerDetail | null;
  channelWindow?: WindowSnapshot<DirectoryChannel, DirectoryMeta> | null;
  loadingChannels?: boolean;
  onChannelWindow?: (direction: WindowDirection) => Promise<void>;
  activeChannel: Channel | null;
  messages: ChatMessage[];
  hasOlderMessages: boolean;
  loadingOlderMessages: boolean;
  loadingMessages?: boolean;
  onLoadOlderMessages: () => void;
  messageWindowOffset?: number;
  draft: string;
  memberWindow?: ListWindow | null;
  loadingMemberWindow?: boolean;
  onMemberWindow?: (direction: WindowDirection) => Promise<void>;
  memberGroups: MemberGroups;
  /** Roles mencionables del servidor, sin `@everyone`. */
  mentionRoleNames?: readonly string[];
  /** Username y roles del usuario actual, para resaltar menciones propias. */
  currentUsername?: string | null;
  currentUserRoleNames?: readonly string[];
  selectedMemberId: string | null;
  membersVisible: boolean;
  muted: boolean;
  deafened: boolean;
  messageAuthor: MessageAuthor;
  hasNewerMessages?: boolean;
  loadingNewerMessages?: boolean;
  onLoadNewerMessages?: () => void;
  onJumpToLatest?: () => void;
  highlightedMessageId?: string | null;
  /** Se está cargando el mensaje elegido en la búsqueda. */
  jumpingToMessage?: boolean;
  /** El usuario puede borrar mensajes ajenos (`manage_messages` o propietario). */
  canManageMessages?: boolean;
  canReact?: boolean;
  onReactMessage?: (message: ChatMessage, emoji: string) => void;
  /** Emojis del servidor, incluidos los eliminados para mostrar mensajes viejos. */
  customEmojis?: readonly ServerEmoji[];
  onSelectChannel: (channelId: string) => void;
  onMoveChannel: (
    channelId: string,
    targetCategoryId: string,
    targetIndex?: number,
  ) => void;
  onMoveCategory: (
    sourceCategoryId: string,
    targetCategoryId: string,
    position: CategoryDropPosition,
  ) => void;
  onCreateChannel: (serverId: string, categoryId?: string) => void;
  onCreateCategory: (serverId: string) => void;
  onOpenServerSettings?: (serverId: string) => void;
  onOpenChannelSettings?: (serverId: string, channelId: string) => void;
  onInviteToServer?: (server: ServerDetail) => void;
  onLeaveServer?: (server: ServerDetail) => void;
  onMarkServerRead?: (serverId: string) => void;
  onEditCategory?: (category: {id: string; name: string}) => void;
  onDeleteCategory?: (category: {
    id: string;
    name: string;
    channelCount: number;
  }) => void;
  onSelectMember: (memberId: string) => void;
  /** Búsqueda de mensajes del servidor activo; sin handler no se muestra la lupa. */
  onSearchMessages?: (
    serverId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<MessageSearchPage>;
  onFocusMessage?: (channelId: string, messageId: string, seq: number) => void;
  onBackToList: () => void;
  onBackToContent: () => void;
  onOpenProfile: () => void;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
  onOpenVoiceChannel?: (serverId: string, channelId: string) => void;
  onOpenVoiceConversation?: (conversationId: string) => void;
  onChangeDraft: (text: string) => void;
  onSendMessage: () => void;
  attachmentTransfer?: AttachmentTransferControls;
  onDownloadAttachment?: DownloadAttachment;
  onEditMessage: (message: ChatMessage, text: string) => Promise<boolean>;
  onDeleteMessage: (message: ChatMessage) => void;
  onReportMessage: (message: ChatMessage) => void;
  onToggleMembers: () => void;
  onReorderingChange: (reordering: boolean) => void;
};

/** Renderiza el servidor activo en layouts de escritorio y compacto. */
export function ServerWorkspace({
  isCompact,
  compactPane,
  activeServerId,
  serverDetail,
  channelWindow,
  loadingChannels,
  onChannelWindow,
  activeChannel,
  messages,
  hasOlderMessages,
  loadingOlderMessages,
  loadingMessages,
  onLoadOlderMessages,
  messageWindowOffset,
  draft,
  memberGroups,
  mentionRoleNames,
  currentUsername,
  currentUserRoleNames,
  memberWindow,
  loadingMemberWindow,
  onMemberWindow,
  selectedMemberId,
  membersVisible,
  muted,
  deafened,
  messageAuthor,
  hasNewerMessages,
  loadingNewerMessages,
  onLoadNewerMessages,
  onJumpToLatest,
  highlightedMessageId,
  jumpingToMessage = false,
  canManageMessages,
  canReact,
  onReactMessage,
  customEmojis = NO_EMOJIS,
  onSelectChannel,
  onMoveChannel,
  onMoveCategory,
  onCreateChannel,
  onCreateCategory,
  onOpenServerSettings,
  onOpenChannelSettings,
  onInviteToServer,
  onLeaveServer,
  onMarkServerRead,
  onEditCategory,
  onDeleteCategory,
  onSelectMember,
  onSearchMessages,
  onFocusMessage,
  onBackToList,
  onBackToContent,
  onOpenProfile,
  onToggleMute,
  onToggleDeafen,
  onOpenVoiceChannel,
  onOpenVoiceConversation,
  onChangeDraft,
  onSendMessage,
  attachmentTransfer,
  onDownloadAttachment,
  onEditMessage,
  onDeleteMessage,
  onReportMessage,
  onToggleMembers,
  onReorderingChange,
}: ServerWorkspaceProps) {
  const [searchVisible, setSearchVisible] = useState(false);
  // Los ajustes del servidor quedan visibles para cualquier miembro: el acceso a cada
  // sección se filtra dentro de la pantalla con `myPermissions`.
  const openServerSettings =
    activeServerId && onOpenServerSettings
      ? () => onOpenServerSettings(activeServerId)
      : undefined;
  // El ajuste del canal sí se oculta desde acá: sin `manage_channels` ni `manage_roles` la
  // pantalla no tiene ninguna pestaña que mostrar, y el `ChannelSidebar` esconde el botón
  // cuando el handler es `undefined`.
  const canOpenChannelSettings =
    grantsPermission(serverDetail?.myPermissions, 'manage_channels') ||
    grantsPermission(serverDetail?.myPermissions, 'manage_roles');

  // El composer necesita `send_messages` a nivel servidor (el detalle ya viaja neto del
  // silencio) y a nivel canal (el layout agrupado lo reporta neto de los overrides):
  // el backend es la red de seguridad real, esto solo bloquea el input a tiempo.
  const serverCanSend = grantsPermission(
    serverDetail?.myPermissions,
    SEND_MESSAGES_PERMISSION,
  );
  const channelCanSend = activeChannel
    ? grantsPermission(activeChannel.myPermissions, SEND_MESSAGES_PERMISSION)
    : true;
  const composerBlocked = !serverCanSend || !channelCanSend;
  const emojiOptions = useMemo(
    () => toEmojiOptions(customEmojis),
    [customEmojis],
  );
  const mentionCandidates = useMemo(
    () =>
      buildMentionCandidates(
        flattenMemberGroups(memberGroups),
        mentionRoleNames && mentionRoleNames.length > 0
          ? mentionRoleNames
          : memberGroups.roles.map(group => group.roleName),
        grantsPermission(
          serverDetail?.myPermissions,
          MENTION_EVERYONE_PERMISSION,
        ),
      ),
    [memberGroups, mentionRoleNames, serverDetail?.myPermissions],
  );
  const mentionAliases = useMemo(() => {
    const aliases: Record<string, string> = {};
    for (const member of flattenMemberGroups(memberGroups)) {
      const username = member.username?.trim().toLowerCase();
      const alias = member.name?.trim();
      if (username && alias && alias.toLowerCase() !== username) {
        aliases[username] = alias;
      }
    }
    return aliases;
  }, [memberGroups]);
  // La razón distingue silencio/revocación global de un override puntual del canal.
  const composerPlaceholder = serverCanSend
    ? 'No podés enviar mensajes en este canal'
    : 'No podés enviar mensajes en este servidor';

  // La voz exige `connect` en los mismos dos niveles que el envío de mensajes: el silencio
  // temporal revoca `connect` (igual que `send_messages`), así que un silenciado no puede
  // ni entrar a la sala. El backend es la red de seguridad; esto solo bloquea el botón a tiempo.
  const serverCanConnect = grantsPermission(
    serverDetail?.myPermissions,
    CONNECT_PERMISSION,
  );
  const channelCanConnect = activeChannel
    ? grantsPermission(activeChannel.myPermissions, CONNECT_PERMISSION)
    : true;
  const voiceBlocked = !serverCanConnect || !channelCanConnect;
  const voiceBlockedReason = serverCanConnect
    ? 'No podés conectarte a la voz en este canal'
    : 'No podés conectarte a la voz en este servidor';
  const openChannelSettings =
    activeServerId && onOpenChannelSettings && canOpenChannelSettings
      ? (channel: {id: string}) =>
          onOpenChannelSettings(activeServerId, channel.id)
      : undefined;
  // Crear, editar, borrar y mover se ofrecen solo con el permiso que los habilita: el
  // `ChannelSidebar` esconde cada botón (y el arrastre) cuando su handler es `undefined`.
  const canManageChannels = grantsPermission(
    serverDetail?.myPermissions,
    'manage_channels',
  );
  const canManageCategories = grantsPermission(
    serverDetail?.myPermissions,
    'manage_categories',
  );
  const createChannel =
    activeServerId && canManageChannels
      ? (categoryId?: string) => onCreateChannel(activeServerId, categoryId)
      : undefined;
  const createCategory =
    activeServerId && canManageCategories
      ? () => onCreateCategory(activeServerId)
      : undefined;

  const sidebar = (compact: boolean) => (
    <ChannelSidebar
      compact={compact || undefined}
      server={serverDetail}
      activeChannelId={activeChannel?.id ?? null}
      onSelectChannel={onSelectChannel}
      channelWindow={channelWindow}
      loadingChannels={loadingChannels}
      onChannelWindow={onChannelWindow}
      onCreateChannel={createChannel}
      onCreateCategory={createCategory}
      onServerSettings={openServerSettings}
      onInviteToServer={onInviteToServer}
      onLeaveServer={onLeaveServer}
      onMarkServerRead={onMarkServerRead}
      onEditCategory={canManageCategories ? onEditCategory : undefined}
      onDeleteCategory={canManageCategories ? onDeleteCategory : undefined}
      onOpenChannelSettings={openChannelSettings}
      dragAndDropEnabled={canManageChannels || canManageCategories}
      onMoveChannel={canManageChannels ? onMoveChannel : undefined}
      onMoveCategory={canManageCategories ? onMoveCategory : undefined}
      onReorderingChange={onReorderingChange}
      onLogout={onOpenProfile}
      muted={muted}
      deafened={deafened}
      onToggleMute={onToggleMute}
      onToggleDeafen={onToggleDeafen}
      onOpenVoiceChannel={onOpenVoiceChannel}
      onOpenVoiceConversation={onOpenVoiceConversation}
    />
  );

  const openSearch =
    activeServerId && serverDetail && onSearchMessages
      ? () => setSearchVisible(true)
      : undefined;

  const channelContent = (compact: boolean) => (
    <View style={styles.main}>
      <ChannelHeader
        channel={activeChannel}
        onBack={compact ? onBackToList : undefined}
        membersVisible={compact ? false : membersVisible}
        onToggleMembers={onToggleMembers}
        onSearch={openSearch}
      />
      {activeChannel?.kind === 'voice' ? (
        <VoiceChannelPanel
          key={activeChannel.id}
          serverId={activeServerId}
          serverName={serverDetail?.name}
          channel={activeChannel}
          userName={messageAuthor.authorName}
          userInitials={messageAuthor.authorInitials}
          userPhoto={messageAuthor.authorPhoto ?? null}
          userCrop={messageAuthor.authorCrop}
          userColor={messageAuthor.authorColor}
          muted={muted}
          deafened={deafened}
          blocked={voiceBlocked}
          blockedReason={voiceBlockedReason}
          onToggleMute={onToggleMute}
          onToggleDeafen={onToggleDeafen}
        />
      ) : (
        <>
          <MessageList
            onDownloadAttachment={onDownloadAttachment}
            channel={activeChannel}
            messages={messages}
            hasOlder={hasOlderMessages}
            loadingOlder={loadingOlderMessages}
            loadingHistory={loadingMessages}
            onLoadOlder={onLoadOlderMessages}
            windowOffset={messageWindowOffset}
            currentUserPhoto={messageAuthor.authorPhoto ?? null}
            currentUserCrop={messageAuthor.authorCrop}
            currentUserName={messageAuthor.authorName}
            currentUserInitials={messageAuthor.authorInitials}
            currentUsername={currentUsername}
            currentUserRoleNames={currentUserRoleNames}
            mentionAliases={mentionAliases}
            hasNewer={hasNewerMessages}
            loadingNewer={loadingNewerMessages}
            onLoadNewer={onLoadNewerMessages}
            onJumpToLatest={onJumpToLatest}
            highlightedMessageId={highlightedMessageId}
            jumpingToMessage={jumpingToMessage}
            canManageMessages={canManageMessages}
            canReact={canReact}
            customEmojis={customEmojis}
            onMessageActions={{
              onEdit: onEditMessage,
              onDelete: onDeleteMessage,
              onReport: onReportMessage,
              onReact: onReactMessage,
            }}
          />
          <MessageInput
            key={activeChannel?.id}
            channelName={activeChannel?.name ?? ''}
            value={draft}
            onChangeText={onChangeDraft}
            onSubmit={composerBlocked ? undefined : onSendMessage}
            attachmentTransfer={attachmentTransfer}
            blocked={composerBlocked}
            blockedPlaceholder={composerPlaceholder}
            customEmojis={emojiOptions}
            mentionCandidates={mentionCandidates}
          />
        </>
      )}
      {searchVisible && activeServerId && serverDetail && onSearchMessages ? (
        <MessageSearchModal
          key={activeServerId}
          server={serverDetail}
          memberGroups={memberGroups}
          onSearchMessages={(query, author, limit, offset) =>
            onSearchMessages(activeServerId, query, author, limit, offset)
          }
          onClose={() => setSearchVisible(false)}
          onSelectResult={result => {
            if (result.seq !== undefined) {
              onFocusMessage?.(result.channelId, result.id, result.seq);
            }
            onSelectChannel(result.channelId);
          }}
          currentUserColor={messageAuthor.authorColor}
          currentUserName={messageAuthor.authorName}
          currentUserInitials={messageAuthor.authorInitials}
          currentUserPhoto={messageAuthor.authorPhoto ?? null}
        />
      ) : null}
    </View>
  );

  if (isCompact) {
    if (compactPane === 'members') {
      return (
        <MemberSidebar
          compact
          memberWindow={memberWindow}
          loading={loadingMemberWindow}
          onWindow={onMemberWindow}
          groups={memberGroups}
          ownerUsername={serverDetail?.ownerUsername}
          onSelectMember={onSelectMember}
          selectedMemberId={selectedMemberId}
          onBack={onBackToContent}
        />
      );
    }
    if (compactPane === 'list') return sidebar(true);
    return channelContent(true);
  }

  return (
    <>
      {sidebar(false)}
      {channelContent(false)}
      {membersVisible ? (
        <MemberSidebar
          memberWindow={memberWindow}
          loading={loadingMemberWindow}
          onWindow={onMemberWindow}
          groups={memberGroups}
          ownerUsername={serverDetail?.ownerUsername}
          onSelectMember={onSelectMember}
          selectedMemberId={selectedMemberId}
        />
      ) : null}
    </>
  );
}

const styles = StyleSheet.create({
  main: {
    flexGrow: 1,
    flexShrink: 1,
    minWidth: 0,
  },
});
