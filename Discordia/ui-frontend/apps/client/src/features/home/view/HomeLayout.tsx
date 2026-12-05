import type {AttachmentTransferControls} from '../../../shared/attachments/useAttachmentTransfers';
import type {DownloadAttachment} from '../../../shared/attachments/MessageAttachmentLink';
import type {ListWindow} from '../../../shared/components/WindowedScroll';
import type {
  DirectoryChannel,
  DirectoryMeta,
} from '../../server/model/ChannelDirectory';
import type {
  WindowSnapshot,
  WindowDirection,
} from '../../../shared/cache/SlidingWindow';
import {useCallback, useEffect, useState} from 'react';
import {Keyboard, Platform, StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import Animated, {
  FadeIn,
  FadeOut,
  SlideInLeft,
  SlideInRight,
} from 'react-native-reanimated';

import type {
  Channel,
  ServerDetail,
  DirectMessageConversation,
  MemberGroups,
  ChatMessage,
  ServerSummary,
  MessageAuthor,
  MessageSearchPage,
} from '../../server/model/ServerModel';
import type {ServerEmoji} from '../../serverEmojis/model/ServerEmojiModel';
import type {FriendsTab} from '../model/HomeModel';
import type {CompactPane} from '../../../shared/hooks/useHomeLayout';
import type {CategoryDropPosition} from '../../server/model/ChannelLayout';
import {ActivityPanel} from './ActivityPanel';
import {DmConversationPanel} from './DmConversationPanel';
import {DmSidebar} from './DmSidebar';
import {FriendsPanel} from './FriendsPanel';
import {ServerSidebar} from '../../server/view/ServerSidebar';
import {ServerWorkspace} from '../../server/view/ServerWorkspace';
import {useHomeSwipeNavigation} from './useHomeSwipeNavigation';

type HomeLayoutProps = {
  isCompact: boolean;
  compactPane: CompactPane;
  mode: string;
  servers: ServerSummary[];
  serverWindow?: ListWindow | null;
  loadingServerWindow?: boolean;
  onServerWindow?: (direction: WindowDirection) => Promise<void>;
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
  friendsTab: FriendsTab;
  directMessages: DirectMessageConversation[];
  activeConversationId: string | null;
  directMessageDrafts: Record<string, string>;
  directMessageMessages: Record<string, ChatMessage[]>;
  highlightedDirectMessageId?: string | null;
  /** Se está cargando el mensaje directo elegido en la búsqueda. */
  jumpingToDirectMessage?: boolean;
  hasOlderDirectMessages: boolean;
  loadingOlderDirectMessages: boolean;
  onLoadOlderDirectMessages: () => void;
  onSearchDirectMessages?: () => void;
  memberWindow?: ListWindow | null;
  loadingMemberWindow?: boolean;
  onMemberWindow?: (direction: WindowDirection) => Promise<void>;
  memberGroups: MemberGroups;
  mentionRoleNames?: readonly string[];
  currentUsername?: string | null;
  currentUserRoleNames?: readonly string[];
  selectedMemberId: string | null;
  membersVisible: boolean;
  muted: boolean;
  deafened: boolean;
  messageAuthor: MessageAuthor;
  onSelectServer: (serverId: string) => void;
  onSelectHome: () => void;
  onCreateServer: () => void;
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
  /** `channelCount` le sirve a la confirmación para decir cuántos canales se van. */
  onDeleteCategory?: (category: {
    id: string;
    name: string;
    channelCount: number;
  }) => void;
  onSelectConversation: (conversationId: string) => void;
  onNewDirectMessage?: () => void;
  onSelectTab: (tab: FriendsTab) => void;
  onBackToList: () => void;
  onBackToContent: () => void;
  onSelectMember: (memberId: string) => void;
  onSearchMessages?: (
    serverId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ) => Promise<MessageSearchPage>;
  hasNewerMessages?: boolean;
  loadingNewerMessages?: boolean;
  onLoadNewerMessages?: () => void;
  onJumpToLatest?: () => void;
  highlightedMessageId?: string | null;
  /** Se está cargando el mensaje de canal elegido en la búsqueda. */
  jumpingToMessage?: boolean;
  onFocusMessage?: (channelId: string, messageId: string, seq: number) => void;
  onOpenFriends: () => void;
  onOpenProfile: () => void;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
  /** Vuelve a la sala de voz conectada desde la franja de "Voz conectada". */
  onOpenVoiceChannel?: (serverId: string, channelId: string) => void;
  /** Vuelve a la conversación de una llamada privada desde la franja, estando en un servidor. */
  onOpenVoiceConversation?: (conversationId: string) => void;
  onChangeDraft: (text: string) => void;
  onSendMessage: () => void;
  channelAttachmentTransfer?: AttachmentTransferControls;
  onDownloadAttachment?: DownloadAttachment;
  directAttachmentTransfer?: (
    conversationId: string,
  ) => AttachmentTransferControls | undefined;
  onChangeDirectMessageDraft: (conversationId: string, text: string) => void;
  onSendDirectMessage: (conversationId: string, text: string) => void;
  onEditDirectMessage: (
    conversationId: string,
    messageId: string,
    text: string,
  ) => Promise<boolean> | void;
  onDeleteDirectMessage: (conversationId: string, messageId: string) => void;
  onEditMessage: (message: ChatMessage, text: string) => Promise<boolean>;
  onDeleteMessage: (message: ChatMessage) => void;
  onReportMessage: (message: ChatMessage) => void;
  /** El usuario puede borrar mensajes ajenos (`manage_messages` o propietario). */
  canManageMessages?: boolean;
  canReact?: boolean;
  onReactMessage?: (message: ChatMessage, emoji: string) => void;
  /** Emojis del servidor activo, para el selector y los mensajes. */
  customEmojis?: readonly ServerEmoji[];
  onToggleMembers: () => void;
};

export function HomeLayout(props: HomeLayoutProps) {
  const {
    isCompact,
    compactPane,
    mode,
    servers,
    serverWindow,
    loadingServerWindow,
    onServerWindow,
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
    friendsTab,
    directMessages,
    activeConversationId,
    directMessageDrafts,
    directMessageMessages,
    highlightedDirectMessageId,
    jumpingToDirectMessage = false,
    hasOlderDirectMessages,
    loadingOlderDirectMessages,
    onLoadOlderDirectMessages,
    onSearchDirectMessages,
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
    onSelectServer,
    onSelectHome,
    onCreateServer,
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
    onSelectConversation,
    onNewDirectMessage,
    onSelectTab,
    onBackToList,
    onBackToContent,
    onSelectMember,
    onSearchMessages,
    hasNewerMessages,
    loadingNewerMessages,
    onLoadNewerMessages,
    onJumpToLatest,
    highlightedMessageId,
    jumpingToMessage = false,
    onFocusMessage,
    onOpenFriends,
    onOpenProfile,
    onToggleMute,
    onToggleDeafen,
    onOpenVoiceChannel,
    onOpenVoiceConversation,
    onChangeDraft,
    onSendMessage,
    channelAttachmentTransfer,
    onDownloadAttachment,
    directAttachmentTransfer,
    onChangeDirectMessageDraft,
    onSendDirectMessage,
    onEditDirectMessage,
    onDeleteDirectMessage,
    onEditMessage,
    onDeleteMessage,
    onReportMessage,
    canManageMessages,
    canReact,
    onReactMessage,
    customEmojis,
    onToggleMembers,
  } = props;

  const activeConversation =
    directMessages.find(c => c.id === activeConversationId) ?? null;

  // El panel de actividad arranca visible solo en web: ahí entra en la columna
  // de al lado de Amigos. En native la lista de amigos es la pantalla de entrada,
  // así que el botón de la cabecera nace apagado.
  const [activityVisible, setActivityVisible] = useState(
    () => Platform.OS === 'web',
  );
  const insets = useSafeAreaInsets();
  const [keyboardVisible, setKeyboardVisible] = useState(false);
  // Mientras se reordenan canales no se debe navegar con el swipe horizontal.
  const [reordering, setReordering] = useState(false);
  const toggleActivity = useCallback(
    () => setActivityVisible(visible => !visible),
    [],
  );

  const swipeHandlers = useHomeSwipeNavigation({
    enabled: isCompact && !keyboardVisible && !reordering,
    mode,
    compactPane,
    activeChannelId: activeChannel?.id ?? null,
    activeConversationId,
    activityVisible,
    onBackToList,
    onBackToContent,
    onOpenFriends,
    onSelectChannel,
    onSelectConversation,
    onToggleActivity: toggleActivity,
    onToggleMembers,
  });
  const {clearTransitionDirection, panHandlers, transitionDirection} =
    swipeHandlers;
  const compactTransitionKey = [
    isCompact ? mode : 'desktop',
    isCompact ? compactPane : '',
    isCompact && mode === 'home' ? activityVisible : '',
    isCompact && compactPane === 'content' && mode !== 'home'
      ? activeChannel?.id
      : '',
    isCompact && compactPane === 'direct-message' ? activeConversationId : '',
  ].join(':');

  useEffect(() => {
    const show = Keyboard.addListener('keyboardDidShow', () =>
      setKeyboardVisible(true),
    );
    const hide = Keyboard.addListener('keyboardDidHide', () =>
      setKeyboardVisible(false),
    );

    return () => {
      show.remove();
      hide.remove();
    };
  }, []);

  useEffect(() => {
    clearTransitionDirection();
  }, [clearTransitionDirection, compactTransitionKey]);

  return (
    <View
      style={[
        styles.row,
        Platform.OS !== 'web' &&
          keyboardVisible && {marginBottom: -insets.bottom},
      ]}
      {...panHandlers}>
      {(!isCompact || compactPane === 'list') && (
        <ServerSidebar
          servers={servers}
          serverWindow={serverWindow}
          loading={loadingServerWindow}
          onWindow={onServerWindow}
          activeServerId={activeServerId}
          isHomeActive={mode === 'home'}
          onSelectServer={onSelectServer}
          onSelectHome={onSelectHome}
          onCreateServer={onCreateServer}
        />
      )}
      <Animated.View
        key={compactTransitionKey}
        entering={
          isCompact
            ? transitionDirection === 'left'
              ? SlideInRight.duration(220)
              : transitionDirection === 'right'
                ? SlideInLeft.duration(220)
                : FadeIn.duration(160)
            : undefined
        }
        exiting={FadeOut.duration(120)}
        style={styles.content}>
        {mode === 'home' ? (
          isCompact ? (
            compactPane === 'list' ? (
              <DmSidebar
                compact
                conversations={directMessages}
                activeConversationId={activeConversationId}
                onSelectConversation={onSelectConversation}
                onNewDirectMessage={onNewDirectMessage}
                onLogout={onOpenProfile}
                onOpenFriends={onOpenFriends}
                muted={muted}
                deafened={deafened}
                onToggleMute={onToggleMute}
                onToggleDeafen={onToggleDeafen}
                onOpenVoiceChannel={onOpenVoiceChannel}
              />
            ) : compactPane === 'direct-message' && activeConversation ? (
              <DmConversationPanel
                key={activeConversation.id}
                conversation={activeConversation}
                onBack={onBackToList}
                draft={directMessageDrafts[activeConversation.id] ?? ''}
                onChangeDraft={onChangeDirectMessageDraft}
                attachmentTransfer={directAttachmentTransfer?.(
                  activeConversation.id,
                )}
                onDownloadAttachment={onDownloadAttachment}
                messages={directMessageMessages[activeConversation.id] ?? []}
                onSubmit={() =>
                  onSendDirectMessage(
                    activeConversation.id,
                    directMessageDrafts[activeConversation.id] ?? '',
                  )
                }
                currentUserName={messageAuthor.authorName}
                currentUserInitials={messageAuthor.authorInitials}
                currentUserPhoto={messageAuthor.authorPhoto ?? null}
                currentUserCrop={messageAuthor.authorCrop}
                onSearch={
                  activeConversation.id.startsWith('draft:')
                    ? undefined
                    : onSearchDirectMessages
                }
                highlightedMessageId={highlightedDirectMessageId}
                jumpingToMessage={jumpingToDirectMessage}
                hasOlderMessages={hasOlderDirectMessages}
                loadingOlderMessages={loadingOlderDirectMessages}
                onLoadOlderMessages={onLoadOlderDirectMessages}
                compact
                onEditMessage={(messageId, text) =>
                  onEditDirectMessage(activeConversation.id, messageId, text)
                }
                onDeleteMessage={messageId =>
                  onDeleteDirectMessage(activeConversation.id, messageId)
                }
                muted={muted}
                deafened={deafened}
                onToggleMute={onToggleMute}
                onToggleDeafen={onToggleDeafen}
              />
            ) : activityVisible ? (
              <ActivityPanel onBack={() => setActivityVisible(false)} />
            ) : (
              <FriendsPanel
                directMessages={directMessages}
                activeConversationId={activeConversationId}
                activeTab={friendsTab}
                onSelectTab={onSelectTab}
                onBack={onBackToList}
                onSelectConversation={onSelectConversation}
                onToggleActivity={() => setActivityVisible(v => !v)}
                activityVisible={activityVisible}
              />
            )
          ) : (
            <>
              <DmSidebar
                conversations={directMessages}
                activeConversationId={activeConversationId}
                onSelectConversation={onSelectConversation}
                onNewDirectMessage={onNewDirectMessage}
                onLogout={onOpenProfile}
                onOpenFriends={onOpenFriends}
                muted={muted}
                deafened={deafened}
                onToggleMute={onToggleMute}
                onToggleDeafen={onToggleDeafen}
                onOpenVoiceChannel={onOpenVoiceChannel}
              />
              {activeConversation ? (
                <DmConversationPanel
                  key={activeConversation.id}
                  conversation={activeConversation}
                  draft={directMessageDrafts[activeConversation.id] ?? ''}
                  onChangeDraft={onChangeDirectMessageDraft}
                  attachmentTransfer={directAttachmentTransfer?.(
                    activeConversation.id,
                  )}
                  onDownloadAttachment={onDownloadAttachment}
                  messages={directMessageMessages[activeConversation.id] ?? []}
                  onSubmit={() =>
                    onSendDirectMessage(
                      activeConversation.id,
                      directMessageDrafts[activeConversation.id] ?? '',
                    )
                  }
                  currentUserName={messageAuthor.authorName}
                  currentUserInitials={messageAuthor.authorInitials}
                  currentUserPhoto={messageAuthor.authorPhoto ?? null}
                  currentUserCrop={messageAuthor.authorCrop}
                  onSearch={
                    activeConversation.id.startsWith('draft:')
                      ? undefined
                      : onSearchDirectMessages
                  }
                  highlightedMessageId={highlightedDirectMessageId}
                  jumpingToMessage={jumpingToDirectMessage}
                  hasOlderMessages={hasOlderDirectMessages}
                  loadingOlderMessages={loadingOlderDirectMessages}
                  onLoadOlderMessages={onLoadOlderDirectMessages}
                  onEditMessage={(messageId, text) =>
                    onEditDirectMessage(activeConversation.id, messageId, text)
                  }
                  onDeleteMessage={messageId =>
                    onDeleteDirectMessage(activeConversation.id, messageId)
                  }
                  muted={muted}
                  deafened={deafened}
                  onToggleMute={onToggleMute}
                  onToggleDeafen={onToggleDeafen}
                />
              ) : (
                <>
                  <FriendsPanel
                    directMessages={directMessages}
                    activeConversationId={activeConversationId}
                    activeTab={friendsTab}
                    onSelectTab={onSelectTab}
                    onSelectConversation={onSelectConversation}
                    onToggleActivity={() => setActivityVisible(v => !v)}
                    activityVisible={activityVisible}
                  />
                  {activityVisible ? <ActivityPanel /> : null}
                </>
              )}
            </>
          )
        ) : (
          <ServerWorkspace
            isCompact={isCompact}
            compactPane={compactPane}
            activeServerId={activeServerId}
            serverDetail={serverDetail}
            channelWindow={channelWindow}
            loadingChannels={loadingChannels}
            onChannelWindow={onChannelWindow}
            activeChannel={activeChannel}
            messages={messages}
            hasOlderMessages={hasOlderMessages}
            loadingOlderMessages={loadingOlderMessages}
            loadingMessages={loadingMessages}
            onLoadOlderMessages={onLoadOlderMessages}
            messageWindowOffset={messageWindowOffset}
            draft={draft}
            memberWindow={memberWindow}
            loadingMemberWindow={loadingMemberWindow}
            onMemberWindow={onMemberWindow}
            memberGroups={memberGroups}
            mentionRoleNames={mentionRoleNames}
            currentUsername={currentUsername}
            currentUserRoleNames={currentUserRoleNames}
            selectedMemberId={selectedMemberId}
            membersVisible={membersVisible}
            muted={muted}
            deafened={deafened}
            messageAuthor={messageAuthor}
            onSelectChannel={onSelectChannel}
            onMoveChannel={onMoveChannel}
            onMoveCategory={onMoveCategory}
            onCreateChannel={onCreateChannel}
            onCreateCategory={onCreateCategory}
            onOpenServerSettings={onOpenServerSettings}
            onOpenChannelSettings={onOpenChannelSettings}
            onInviteToServer={onInviteToServer}
            onLeaveServer={onLeaveServer}
            onMarkServerRead={onMarkServerRead}
            onEditCategory={onEditCategory}
            onDeleteCategory={onDeleteCategory}
            onSelectMember={onSelectMember}
            onSearchMessages={onSearchMessages}
            hasNewerMessages={hasNewerMessages}
            loadingNewerMessages={loadingNewerMessages}
            onLoadNewerMessages={onLoadNewerMessages}
            onJumpToLatest={onJumpToLatest}
            highlightedMessageId={highlightedMessageId}
            jumpingToMessage={jumpingToMessage}
            onFocusMessage={onFocusMessage}
            onBackToList={onBackToList}
            onBackToContent={onBackToContent}
            onOpenProfile={onOpenProfile}
            onToggleMute={onToggleMute}
            onToggleDeafen={onToggleDeafen}
            onOpenVoiceChannel={onOpenVoiceChannel}
            onOpenVoiceConversation={onOpenVoiceConversation}
            onChangeDraft={onChangeDraft}
            onSendMessage={onSendMessage}
            attachmentTransfer={channelAttachmentTransfer}
            onDownloadAttachment={onDownloadAttachment}
            onEditMessage={onEditMessage}
            onDeleteMessage={onDeleteMessage}
            onReportMessage={onReportMessage}
            canManageMessages={canManageMessages}
            canReact={canReact}
            onReactMessage={onReactMessage}
            customEmojis={customEmojis}
            onToggleMembers={onToggleMembers}
            onReorderingChange={setReordering}
          />
        )}
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  row: {
    flex: 1,
    flexDirection: 'row',
    overflow: 'hidden',
  },
  content: {
    flex: 1,
    flexDirection: 'row',
    minWidth: 0,
    overflow: 'hidden',
  },
});
