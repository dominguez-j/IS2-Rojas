import {useCallback, useEffect, useMemo, useRef, useState} from 'react';

import {Screen, useToast, colors} from '@discordia/design-system';

import type {
  ChatMessage,
  DirectMessageConversation,
  ServerDetail,
} from '../../server/model/ServerModel';
import type {HomeLocation} from '../model/HomeModel';
import type {ServerRepository} from '../../server/model/ServerRepository';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {ServerEmojiRepository} from '../../serverEmojis/model/ServerEmojiRepository';
import {ConfirmDeleteMessageModal} from '../../server/view/ConfirmDeleteMessageModal';
import {LeaveServerModal} from '../../server/view/components/LeaveServerModal';
import {useLeaveServerViewModel} from '../../server/viewmodel/useLeaveServerViewModel';
import type {ReadStateRepository} from '../../server/model/ReadStateRepository';
import {useServerWorkspaceViewModel} from '../../server/viewmodel/useServerWorkspaceViewModel';
import {ServerWorkspaceModals} from '../../server/view/ServerWorkspaceModals';
import type {OwnershipTransfer} from '../../transferOwnership/model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../../transferOwnership/model/OwnershipTransferRepository';
import {ReceivedOwnershipTransferModal} from '../../transferOwnership/view/ReceivedOwnershipTransferModal';
import {useReceivedOwnershipTransfersViewModel} from '../../transferOwnership/viewmodel/useReceivedOwnershipTransfersViewModel';
import {useDirectMessagesViewModel} from '../viewmodel/useDirectMessagesViewModel';
import {useIncomingMessageSound} from '../viewmodel/useIncomingMessageSound';
import {useFriendsViewModel} from '../viewmodel/useFriendsViewModel';
import {useStartDirectMessage} from '../viewmodel/useStartDirectMessage';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';
import {DmMessageSearchModal} from './DmMessageSearchModal';
import {HomeLayout} from './HomeLayout';
import {HomeModals} from './HomeModals';
import {NewDirectMessageModal} from './NewDirectMessageModal';
import {subscribeToUserActivity} from '../../../shared/activity/subscribeToUserActivity';
import {useAudioControls} from '../../../shared/hooks/useAudioControls';
import {useVoiceAudioSync} from '../../voice/viewmodel/useVoiceSession';
import {
  draftCallMessage,
  usePrivateCalls,
} from '../../voice/viewmodel/usePrivateCalls';
import {useDirectMessages} from '../../../shared/hooks/useDirectMessages';
import {useAttachmentTransfers} from '../../../shared/attachments/useAttachmentTransfers';
import {
  attachmentDownloadErrorMessage,
  type RequestAttachmentDownload,
} from '../../../shared/attachments/data/requestAttachmentDownload';
import {openAttachmentDownload} from '../../../shared/attachments/data/openAttachmentDownload';
import type {MessagingSocket} from '../../server/data/MessagingSocket';
import {useHomeLayout} from '../../../shared/hooks/useHomeLayout';
import type {ServerInterestController} from '../../../shared/realtime/application/ServerInterestController';
import {
  useProfile,
  usePublicProfiles,
} from '../../../shared/profile/ProfileProvider';
import type {ServerIconRepository} from '../../serverIcons/model/ServerIconRepository';
import {useServerIconsInSummaries} from '../../serverIcons/viewmodel/useServerIconsInSummaries';

type HomeScreenProps = {
  repository: ServerRepository;
  serverInterest?: Pick<ServerInterestController, 'select'>;
  roleRepository: RoleRepository;
  /** Transferencias de propiedad recibidas; sin repository no se consultan. */
  ownershipTransferRepository?: OwnershipTransferRepository | null;
  /** Indicadores de no leídos de canales y servidores. */
  readStateRepository?: ReadStateRepository | null;
  /** Mensajes directos reales; sin repository la UI sigue usando el mock. */
  directMessageRepository?: DirectMessageRepository | null;
  attachmentSocket?: Pick<MessagingSocket, 'checkAttachment'>;
  requestAttachmentDownload?: RequestAttachmentDownload;
  /** Emojis personalizados de los servidores; sin repository el chat no los ofrece. */
  emojiRepository?: ServerEmojiRepository | null;
  /** Íconos de los servidores; sin repository la barra muestra las iniciales. */
  iconRepository?: ServerIconRepository | null;
  onLogout: () => void;
  /** Solo llega en plataformas que soportan ingreso con PIN (mobile). */
  onConfigurePin?: () => void;
  onOpenTwoFactorSettings?: () => void;
  onOpenPoints?: () => void;
  onOpenBlockedUsers?: () => void;
  onOpenAccountSwitcher?: () => void;
  onCreateServer: () => void;
  onCreateChannel: (serverId: string, categoryId?: string) => void;
  onCreateCategory: (serverId: string) => void;
  /** `tab` abre una solapa puntual de los ajustes (p. ej. `delete`). */
  onOpenServerSettings?: (serverId: string, tab?: 'delete') => void;
  onOpenChannelSettings?: (serverId: string, channelId: string) => void;
  onInviteToServer?: (server: ServerDetail) => void;
  currentUsername: string | null;
  selectServerId?: string | string[];
  refreshToken?: string | string[];
  /** Ubicación que traía la URL al montar (refresh o link): se restaura una sola vez. */
  initialLocation?: HomeLocation;
  /** Avisa cada cambio de ubicación para que la ruta la refleje en la URL. */
  onLocationChange?: (location: HomeLocation) => void;
};

/**
 * Orquesta la experiencia de inicio: perfil, amigos y mensajes directos.
 * El estado y las acciones propios de un servidor viven en
 * `useServerWorkspaceViewModel`.
 */
export function HomeScreen({
  repository,
  roleRepository,
  ownershipTransferRepository = null,
  readStateRepository = null,
  directMessageRepository = null,
  attachmentSocket,
  requestAttachmentDownload,
  emojiRepository = null,
  iconRepository = null,
  onLogout,
  onConfigurePin,
  onOpenTwoFactorSettings,
  onOpenPoints,
  onOpenBlockedUsers,
  onOpenAccountSwitcher,
  onCreateServer,
  onCreateChannel,
  onCreateCategory,
  onOpenServerSettings,
  onOpenChannelSettings,
  onInviteToServer,
  currentUsername,
  selectServerId,
  refreshToken,
  initialLocation,
  onLocationChange,
  serverInterest,
}: HomeScreenProps) {
  const layout = useHomeLayout();
  const audio = useAudioControls();
  useVoiceAudioSync(audio.muted, audio.deafened);
  const privateCalls = usePrivateCalls();
  const publicProfiles = usePublicProfiles();
  const {
    viewModel: profileViewModel,
    compactProfile: compactResource,
    fullProfile: fullResource,
  } = useProfile();
  const {recordActivity} = profileViewModel;
  const profile = fullResource.data;
  const compactProfile = compactResource.data;
  const {showToast} = useToast();
  const downloadAttachment = useCallback(
    async (uploadId: string, signal: AbortSignal) => {
      if (!requestAttachmentDownload) return;

      try {
        const url = await requestAttachmentDownload(uploadId, signal);
        if (!signal.aborted) await openAttachmentDownload(url);
      } catch (error) {
        if (!signal.aborted) {
          showToast({
            message: attachmentDownloadErrorMessage(error),
            tone: 'error',
          });
        }
      }
    },
    [requestAttachmentDownload, showToast],
  );
  const attachmentComposer = useAttachmentTransfers(attachmentSocket, message =>
    showToast({message}),
  );

  const messageAuthorName =
    profile?.alias.trim() ||
    compactProfile?.alias.trim() ||
    profile?.username ||
    compactProfile?.username ||
    currentUsername ||
    '';
  const messageAuthor = useMemo(
    () => ({
      authorId:
        profile?.username ??
        compactProfile?.username ??
        currentUsername ??
        profile?.profileId ??
        'current-user',
      authorName: messageAuthorName,
      authorInitials: messageAuthorName.slice(0, 2).toUpperCase(),
      authorColor:
        compactProfile?.fallbackColor ??
        profile?.fallbackColor ??
        colors.accent,
      authorPhoto: compactProfile
        ? compactProfile.photo
        : profile?.photo || null,
      authorCrop: compactProfile
        ? compactProfile.avatarCrop
        : profile?.avatarCrop,
    }),
    [
      messageAuthorName,
      profile?.fallbackColor,
      profile?.photo,
      profile?.profileId,
      profile?.username,
      profile?.avatarCrop,
      compactProfile,
      currentUsername,
    ],
  );

  // El sonido de mensajes necesita la conversación abierta, que se conoce
  // después del workspace: las menciones lo llaman a través de esta ref.
  const messageSoundRef = useRef<(() => void) | null>(null);
  const playMentionSound = useCallback(() => messageSoundRef.current?.(), []);
  const serverWorkspace = useServerWorkspaceViewModel({
    repository,
    roleRepository,
    emojiRepository,
    readStateRepository,
    messageAuthor,
    profile,
    selectedMemberId: layout.selectedMemberId,
    selectServerId,
    refreshToken,
    onNewMention: playMentionSound,
  });
  const {
    activeServerId,
    refreshServerDetail,
    removeServer,
    deleteError,
    messageDeleteError,
  } = serverWorkspace;
  const watchedServerId =
    serverWorkspace.mode === 'server' ? activeServerId : null;
  useEffect(() => {
    serverInterest?.select(
      watchedServerId,
      watchedServerId
        ? () => {
            showToast({
              message:
                'No se pudo activar la actualización en vivo del servidor.',
            });
          }
        : undefined,
    );
  }, [serverInterest, showToast, watchedServerId]);

  useEffect(() => () => serverInterest?.select(null), [serverInterest]);

  const leaveServer = useLeaveServerViewModel({
    repository,
    currentUsername,
    onLeft: removeServer,
  });
  const directMessagesViewModel = useDirectMessagesViewModel(
    repository,
    directMessageRepository,
  );
  const friendsViewModel = useFriendsViewModel();
  const [draftConversations, setDraftConversations] = useState<
    DirectMessageConversation[]
  >([]);
  const {directMessages: dmConversations} = directMessagesViewModel;
  const allDmConversations = useMemo(
    () => [
      ...draftConversations.filter(draft => {
        const username = draft.username?.trim().toLowerCase();
        return (
          !username ||
          !dmConversations.some(
            conversation =>
              conversation.username?.trim().toLowerCase() === username,
          )
        );
      }),
      ...dmConversations,
    ],
    [dmConversations, draftConversations],
  );
  const directMessages = useDirectMessages(
    messageAuthor,
    allDmConversations,
    directMessageRepository,
    directMessagesViewModel.refreshSoon,
  );
  const startDirectMessage = useStartDirectMessage({
    publicProfiles,
    currentUsername,
    conversations: allDmConversations,
  });
  const restoredLocationRef = useRef(false);
  useEffect(() => {
    if (restoredLocationRef.current) return;
    restoredLocationRef.current = true;
    if (initialLocation?.serverId) {
      if (initialLocation.channelId) {
        serverWorkspace.selectServerChannel(
          initialLocation.serverId,
          initialLocation.channelId,
        );
      } else {
        serverWorkspace.selectServer(initialLocation.serverId);
      }
    } else if (initialLocation?.conversationId) {
      directMessages.setActiveConversationId(initialLocation.conversationId);
    }
  }, [directMessages, initialLocation, serverWorkspace]);

  const locationServerId =
    serverWorkspace.mode === 'server' ? activeServerId : null;
  const locationChannelId = locationServerId
    ? serverWorkspace.activeChannelId
    : null;
  // Los borradores todavía no existen en el backend: no tiene sentido llevarlos a la URL.
  const locationConversationId =
    !locationServerId &&
    directMessages.activeConversationId &&
    !directMessages.activeConversationId.startsWith('draft:')
      ? directMessages.activeConversationId
      : null;
  const playMessageSound = useIncomingMessageSound({
    repository: directMessageRepository,
    openConversationId: locationConversationId,
    doNotDisturb: compactProfile?.state === 'do-not-disturb',
  });
  useEffect(() => {
    messageSoundRef.current = playMessageSound;
  }, [playMessageSound]);

  // El primer render todavía no aplicó la ubicación restaurada: avisarlo borraría la URL.
  const locationReportedRef = useRef(false);
  useEffect(() => {
    if (!locationReportedRef.current) {
      locationReportedRef.current = true;
      return;
    }
    onLocationChange?.({
      ...(locationServerId ? {serverId: locationServerId} : {}),
      ...(locationChannelId ? {channelId: locationChannelId} : {}),
      ...(locationConversationId
        ? {conversationId: locationConversationId}
        : {}),
    });
  }, [
    locationServerId,
    locationChannelId,
    locationConversationId,
    onLocationChange,
  ]);

  const activeDmConversation =
    allDmConversations.find(
      conversation => conversation.id === directMessages.activeConversationId,
    ) ?? null;

  const [newDirectMessageVisible, setNewDirectMessageVisible] = useState(false);
  const [dmSearchVisible, setDmSearchVisible] = useState(false);
  const [profileVisible, setProfileVisible] = useState(false);
  const [memberAvatarPreviewVisible, setMemberAvatarPreviewVisible] =
    useState(false);
  // La confirmación es la misma que en los canales: borrar no se deshace.
  const [directMessageToDelete, setDirectMessageToDelete] = useState<{
    conversationId: string;
    message: ChatMessage;
  } | null>(null);
  const [deletingDirectMessage, setDeletingDirectMessage] = useState(false);
  const [directMessageDeleteError, setDirectMessageDeleteError] = useState<
    string | null
  >(null);
  const clearServerWorkspaceError = serverWorkspace.clearError;

  const clearDirectMessagesError = directMessagesViewModel.clearError;
  const clearError = useCallback(() => {
    clearServerWorkspaceError();
    clearDirectMessagesError();
  }, [clearDirectMessagesError, clearServerWorkspaceError]);

  const handleTransferAccepted = useCallback(
    (transfer: OwnershipTransfer) => {
      showToast({
        tone: 'success',
        message: `Ahora sos el propietario de ${transfer.serverName}.`,
        testID: 'ownership-transfer-accepted-toast',
      });
      if (transfer.serverId === activeServerId) {
        void refreshServerDetail();
      }
    },
    [activeServerId, refreshServerDetail, showToast],
  );

  const handleTransferRejected = useCallback(
    (transfer: OwnershipTransfer) => {
      showToast({
        message: `Rechazaste la transferencia de ${transfer.serverName}.`,
        testID: 'ownership-transfer-rejected-toast',
      });
    },
    [showToast],
  );

  const receivedTransfers = useReceivedOwnershipTransfersViewModel(
    ownershipTransferRepository,
    {onAccepted: handleTransferAccepted, onRejected: handleTransferRejected},
  );
  const {clearError: clearTransferError} = receivedTransfers;

  useEffect(() => {
    if (receivedTransfers.error) {
      showToast({
        message: receivedTransfers.error,
        testID: 'ownership-transfer-error-toast',
        onDismiss: clearTransferError,
      });
    }
  }, [clearTransferError, receivedTransfers.error, showToast]);

  useEffect(() => {
    const message =
      serverWorkspace.error ??
      directMessagesViewModel.error ??
      directMessages.error ??
      profileViewModel.error;
    // `ToastProvider` admite un solo toast: mientras un modal de borrado
    // muestra su propio error (`deleteError` / `messageDeleteError`), el global
    // no lo repite, o el último en llegar pisaría al anterior.
    if (
      !message ||
      deleteError ||
      messageDeleteError ||
      directMessageDeleteError
    ) {
      return;
    }

    showToast({
      message,
      testID: 'home-error-message',
      onDismiss: () => {
        clearError();
        directMessages.clearError();
      },
    });
  }, [
    clearError,
    deleteError,
    directMessageDeleteError,
    directMessages,
    directMessagesViewModel.error,
    messageDeleteError,
    profileViewModel.error,
    serverWorkspace.error,
    showToast,
  ]);

  useEffect(() => subscribeToUserActivity(recordActivity), [recordActivity]);

  const handleSelectMember = (memberId: string) => {
    layout.setSelectedMemberId(memberId);
    setMemberAvatarPreviewVisible(false);
  };

  const closePublicProfile = () => layout.setSelectedMemberId(null);

  const selectedMemberUsername =
    serverWorkspace.selectedMember?.username ??
    serverWorkspace.selectedMember?.id;
  const selectedMemberIsCurrentUser =
    !!selectedMemberUsername &&
    !!currentUsername &&
    selectedMemberUsername.toLowerCase() === currentUsername.toLowerCase();
  const memberCallsAvailable =
    privateCalls.available && !selectedMemberIsCurrentUser;

  const addDraftConversation = (conversation: DirectMessageConversation) => {
    if (!conversation.id.startsWith('draft:')) return;

    const username = conversation.username?.trim().toLowerCase();
    setDraftConversations(current =>
      current.some(item =>
        username
          ? item.username?.trim().toLowerCase() === username
          : item.id === conversation.id,
      )
        ? current
        : [...current, conversation],
    );
    directMessages.setDirectMessageMessages(current =>
      conversation.id in current
        ? current
        : {...current, [conversation.id]: []},
    );
    directMessages.setDirectMessageDrafts(current =>
      conversation.id in current
        ? current
        : {...current, [conversation.id]: ''},
    );
  };

  /**
   * Abre la conversación del miembro seleccionado: la existente o un borrador local
   * (el servidor la crea con el primer mensaje). Devuelve null si no hay miembro o es el propio usuario.
   */
  const openSelectedMemberDm = (): DirectMessageConversation | null => {
    const member = serverWorkspace.selectedMember;
    if (!member || selectedMemberIsCurrentUser) return null;

    const memberUsername = member.username?.trim().toLowerCase();
    const existingDm = memberUsername
      ? allDmConversations.find(
          dm => dm.username?.trim().toLowerCase() === memberUsername,
        )
      : undefined;
    if (existingDm) {
      directMessages.setActiveConversationId(existingDm.id);
      return existingDm;
    }

    const username = member.username ?? member.name;
    const newDm: DirectMessageConversation = {
      id: `draft:${username}`,
      name: member.name,
      initials: member.initials,
      color: member.color,
      state: member.state,
      username: member.username,
      description: member.description,
      photo: member.photo,
    };
    addDraftConversation(newDm);
    directMessages.setActiveConversationId(newDm.id);
    return newDm;
  };

  const handleMessagePress = () => {
    if (!openSelectedMemberDm()) return;

    layout.handleSelectHome(serverWorkspace.selectHome);
    closePublicProfile();
  };

  const handleCallPress = (video: boolean) => {
    // Con otra llamada en curso no se puede llamar: en ese caso no se navega a la conversación sin llamar.
    if (privateCalls.phase !== 'idle') return;
    const dm = openSelectedMemberDm();
    if (!dm) return;

    layout.handleSelectHome(serverWorkspace.selectHome);
    closePublicProfile();
    if (dm.id.startsWith('draft:')) {
      privateCalls.notify(dm.id, draftCallMessage(dm.name));
      return;
    }
    void privateCalls.start(
      {conversationId: dm.id, username: dm.username ?? dm.name, name: dm.name},
      {video},
    );
  };

  const handleOpenNewDirectMessage = () => {
    startDirectMessage.clearError();
    setNewDirectMessageVisible(true);
  };

  const closeNewDirectMessage = () => {
    if (startDirectMessage.isStarting) return;
    setNewDirectMessageVisible(false);
    startDirectMessage.clearError();
  };

  const handleStartDirectMessage = async (username: string) => {
    const conversation = await startDirectMessage.start(username);
    if (!conversation) return;

    addDraftConversation(conversation);
    layout.handleSelectConversation(
      directMessages.setActiveConversationId,
      conversation.id,
    );
    setNewDirectMessageVisible(false);
  };

  const handleReportMemberPress = () => {
    const member = serverWorkspace.selectedMember;
    if (!member || selectedMemberIsCurrentUser) return;

    // El perfil y el modal de reporte son dos FadeModal: se cierra el perfil
    // antes de abrir el reporte para no apilar overlays.
    closePublicProfile();
    serverWorkspace.handleRequestReportMember(member);
  };

  const serversWithIcons = useServerIconsInSummaries(
    iconRepository,
    serverWorkspace.servers,
    currentUsername,
  );

  return (
    <Screen>
      <HomeLayout
        isCompact={layout.isCompact}
        compactPane={layout.compactPane}
        mode={serverWorkspace.mode}
        servers={serversWithIcons}
        serverWindow={serverWorkspace.serverWindow}
        loadingServerWindow={serverWorkspace.loadingServerWindow}
        onServerWindow={serverWorkspace.loadServerWindow}
        activeServerId={serverWorkspace.activeServerId}
        serverDetail={serverWorkspace.serverDetail}
        memberWindow={serverWorkspace.memberWindow}
        loadingMemberWindow={serverWorkspace.loadingMemberWindow}
        onMemberWindow={serverWorkspace.loadMemberWindow}
        channelWindow={serverWorkspace.channelWindow}
        loadingChannels={serverWorkspace.loadingChannels}
        onChannelWindow={serverWorkspace.loadChannelWindow}
        activeChannel={serverWorkspace.activeChannel}
        messages={serverWorkspace.messages}
        hasOlderMessages={serverWorkspace.hasOlder}
        loadingOlderMessages={serverWorkspace.loadingOlder}
        loadingMessages={serverWorkspace.loadingHistory}
        onLoadOlderMessages={() => void serverWorkspace.loadOlderMessages()}
        draft={serverWorkspace.draft}
        friendsTab={friendsViewModel.friendsTab}
        directMessages={allDmConversations}
        activeConversationId={directMessages.activeConversationId}
        directMessageDrafts={directMessages.directMessageDrafts}
        directMessageMessages={directMessages.directMessageMessages}
        hasOlderDirectMessages={directMessages.hasOlderMessages}
        loadingOlderDirectMessages={directMessages.loadingOlderMessages}
        onLoadOlderDirectMessages={directMessages.loadOlderMessages}
        memberGroups={serverWorkspace.displayedMemberGroups}
        mentionRoleNames={serverWorkspace.mentionRoleNames}
        currentUsername={serverWorkspace.currentUsername}
        currentUserRoleNames={serverWorkspace.currentUserRoleNames}
        selectedMemberId={layout.selectedMemberId}
        membersVisible={serverWorkspace.membersVisible}
        muted={audio.muted}
        deafened={audio.deafened}
        messageAuthor={messageAuthor}
        onSelectServer={id =>
          layout.handleSelectServer(serverWorkspace.selectServer, id)
        }
        onSelectHome={() => {
          directMessages.setActiveConversationId(null);
          layout.handleSelectHome(serverWorkspace.selectHome);
        }}
        onCreateServer={onCreateServer}
        onSelectChannel={id =>
          layout.handleSelectChannel(serverWorkspace.selectChannel, id)
        }
        onMoveChannel={serverWorkspace.moveChannel}
        onEditCategory={serverWorkspace.handleEditCategory}
        onMoveCategory={serverWorkspace.moveCategory}
        onDeleteCategory={serverWorkspace.handleRequestDeleteCategory}
        onCreateChannel={onCreateChannel}
        onCreateCategory={onCreateCategory}
        onOpenServerSettings={onOpenServerSettings}
        onOpenChannelSettings={onOpenChannelSettings}
        onInviteToServer={onInviteToServer}
        onLeaveServer={leaveServer.open}
        onMarkServerRead={serverWorkspace.markServerRead}
        onEditMessage={serverWorkspace.handleEditMessage}
        onDeleteMessage={serverWorkspace.handleRequestDeleteMessage}
        onReportMessage={serverWorkspace.handleRequestReportMessage}
        canManageMessages={serverWorkspace.canManageMessages}
        canReact={serverWorkspace.canReact}
        onReactMessage={(message, emoji) =>
          void serverWorkspace.toggleReaction(message.id, emoji)
        }
        customEmojis={serverWorkspace.customEmojis}
        onSelectConversation={id =>
          layout.handleSelectConversation(
            directMessages.setActiveConversationId,
            id,
          )
        }
        onNewDirectMessage={handleOpenNewDirectMessage}
        onSearchDirectMessages={
          directMessageRepository ? () => setDmSearchVisible(true) : undefined
        }
        highlightedDirectMessageId={directMessages.highlightedMessageId}
        jumpingToDirectMessage={directMessages.focusingMessage}
        onSelectTab={friendsViewModel.selectFriendsTab}
        onBackToList={layout.handleBackToList}
        onBackToContent={() => layout.setCompactPane('content')}
        onSelectMember={handleSelectMember}
        onSearchMessages={(serverId, query, author, limit, offset) =>
          repository.searchMessages(serverId, query, author, limit, offset)
        }
        messageWindowOffset={serverWorkspace.messageWindowOffset}
        hasNewerMessages={serverWorkspace.hasNewer}
        loadingNewerMessages={serverWorkspace.loadingNewer}
        onLoadNewerMessages={serverWorkspace.loadNewerMessages}
        onJumpToLatest={serverWorkspace.reloadLatestMessages}
        highlightedMessageId={serverWorkspace.highlightedMessageId}
        jumpingToMessage={serverWorkspace.focusingMessage}
        onFocusMessage={serverWorkspace.focusMessage}
        onOpenFriends={() =>
          layout.handleOpenFriends(directMessages.setActiveConversationId)
        }
        onOpenProfile={() => setProfileVisible(true)}
        onToggleMute={audio.toggleMute}
        onToggleDeafen={audio.toggleDeafen}
        onOpenVoiceChannel={(serverId, channelId) => {
          serverWorkspace.selectServerChannel(serverId, channelId);
          layout.setCompactPane('content');
        }}
        onOpenVoiceConversation={conversationId => {
          // Una llamada privada se ve en la conversación de mensajes directos: se vuelve a inicio y se abre.
          layout.handleSelectHome(serverWorkspace.selectHome);
          layout.handleSelectConversation(
            directMessages.setActiveConversationId,
            conversationId,
          );
        }}
        onChangeDraft={serverWorkspace.setDraft}
        onSendMessage={() => void serverWorkspace.sendMessage()}
        onDownloadAttachment={
          requestAttachmentDownload ? downloadAttachment : undefined
        }
        channelAttachmentTransfer={
          serverWorkspace.activeChannel
            ? attachmentComposer(
                'channel:' + serverWorkspace.activeChannel.id,
                repository.sendMessageWithAttachment
                  ? serverWorkspace.sendMessageWithAttachment
                  : undefined,
              )
            : undefined
        }
        directAttachmentTransfer={conversationId => {
          const recipient = allDmConversations
            .find(item => item.id === conversationId)
            ?.username?.trim()
            .toLowerCase();
          if (
            !recipient ||
            !directMessageRepository?.sendDirectMessageWithAttachment
          )
            return undefined;
          // El primer ACK cambia el ID provisional de la conversación, pero conserva al destinatario.
          return attachmentComposer('dm:' + recipient, attempt =>
            directMessages.sendDirectMessageWithAttachment(
              conversationId,
              directMessages.directMessageDrafts[conversationId] ?? '',
              attempt,
            ),
          );
        }}
        onChangeDirectMessageDraft={
          directMessages.handleChangeDirectMessageDraft
        }
        onSendDirectMessage={(conversationId, text) => {
          void directMessages
            .handleSendDirectMessage(conversationId, text)
            .catch(() => undefined);
        }}
        onEditDirectMessage={directMessages.editDirectMessage}
        onDeleteDirectMessage={(conversationId, messageId) => {
          const message = directMessages.directMessageMessages[
            conversationId
          ]?.find(item => item.id === messageId);
          if (message) {
            setDirectMessageToDelete({conversationId, message});
            setDirectMessageDeleteError(null);
          }
        }}
        onToggleMembers={() => {
          if (layout.isCompact) {
            layout.setCompactPane(
              layout.compactPane === 'members' ? 'content' : 'members',
            );
          } else {
            serverWorkspace.setMembersVisible(visible => !visible);
          }
        }}
      />
      <HomeModals
        profileViewModel={profileViewModel}
        profileVisible={profileVisible}
        onProfileClose={() => setProfileVisible(false)}
        onLogout={onLogout}
        onConfigurePin={onConfigurePin}
        onOpenTwoFactorSettings={onOpenTwoFactorSettings}
        onOpenPoints={onOpenPoints}
        onOpenBlockedUsers={onOpenBlockedUsers}
        onOpenAccountSwitcher={onOpenAccountSwitcher}
        selectedMember={serverWorkspace.selectedMember}
        memberAvatarPreviewVisible={memberAvatarPreviewVisible}
        onMemberAvatarPreviewClose={() => setMemberAvatarPreviewVisible(false)}
        onClosePublicProfile={closePublicProfile}
        onOpenMemberAvatarPreview={() => setMemberAvatarPreviewVisible(true)}
        onCallPress={
          memberCallsAvailable ? () => handleCallPress(false) : undefined
        }
        onVideoCallPress={
          memberCallsAvailable ? () => handleCallPress(true) : undefined
        }
        onMessagePress={
          selectedMemberIsCurrentUser ? undefined : handleMessagePress
        }
        onReportMemberPress={
          selectedMemberIsCurrentUser ? undefined : handleReportMemberPress
        }
      />
      <ServerWorkspaceModals
        categoryToEdit={serverWorkspace.categoryToEdit}
        onCategoryEditCancel={serverWorkspace.cancelCategoryEdit}
        onCategorySave={serverWorkspace.handleSaveCategory}
        onCategorySaved={serverWorkspace.finishCategoryEdit}
        deleteTarget={serverWorkspace.deleteTarget}
        deleteError={serverWorkspace.deleteError}
        onDeleteErrorDismiss={serverWorkspace.clearDeleteError}
        deleting={serverWorkspace.deleting}
        onDeleteConfirm={() => void serverWorkspace.confirmDelete()}
        onDeleteCancel={serverWorkspace.closeDeleteConfirmation}
        messageToDelete={serverWorkspace.messageToDelete}
        messageDeleteError={serverWorkspace.messageDeleteError}
        onMessageDeleteErrorDismiss={serverWorkspace.clearMessageDeleteError}
        deletingMessage={serverWorkspace.deletingMessage}
        onMessageDeleteConfirm={() =>
          void serverWorkspace.confirmMessageDelete()
        }
        onMessageDeleteCancel={serverWorkspace.closeMessageDeleteConfirmation}
        reportTarget={serverWorkspace.reportTarget}
        reportReason={serverWorkspace.reportReason}
        onReportReasonChange={serverWorkspace.reportSetReason}
        reportSubmitting={serverWorkspace.reportSubmitting}
        reportError={serverWorkspace.reportError}
        onReportSubmit={() => {
          void serverWorkspace.reportSubmit().then(submitted => {
            if (submitted) {
              showToast({
                tone: 'success',
                message: 'Reporte enviado correctamente',
                testID: 'report-success',
              });
            }
          });
        }}
        onReportCancel={serverWorkspace.reportClose}
      />
      {newDirectMessageVisible ? (
        <NewDirectMessageModal
          isSubmitting={startDirectMessage.isStarting}
          error={startDirectMessage.error}
          onCancel={closeNewDirectMessage}
          onClearError={startDirectMessage.clearError}
          onSubmit={username => void handleStartDirectMessage(username)}
        />
      ) : null}
      {dmSearchVisible && activeDmConversation && directMessageRepository ? (
        <DmMessageSearchModal
          conversation={activeDmConversation}
          currentUsername={currentUsername}
          currentUserColor={messageAuthor.authorColor}
          currentUserName={messageAuthor.authorName}
          currentUserInitials={messageAuthor.authorInitials}
          currentUserPhoto={messageAuthor.authorPhoto ?? null}
          onSearchMessages={(query, author, limit, offset) =>
            directMessageRepository.searchDirectMessages(
              activeDmConversation.id,
              query,
              author,
              limit,
              offset,
            )
          }
          onClose={() => setDmSearchVisible(false)}
          onSelectResult={result => {
            directMessages.focusMessage(
              activeDmConversation.id,
              result.id,
              result.seq ?? 0,
            );
            setDmSearchVisible(false);
          }}
        />
      ) : null}
      <ConfirmDeleteMessageModal
        message={directMessageToDelete?.message ?? null}
        error={directMessageDeleteError}
        isDeleting={deletingDirectMessage}
        onErrorDismiss={() => setDirectMessageDeleteError(null)}
        onConfirm={() => {
          if (!directMessageToDelete || deletingDirectMessage) return;
          setDeletingDirectMessage(true);
          setDirectMessageDeleteError(null);
          void directMessages
            .deleteDirectMessage(
              directMessageToDelete.conversationId,
              directMessageToDelete.message.id,
            )
            .then(failure => {
              if (failure) {
                setDirectMessageDeleteError(failure);
              } else {
                setDirectMessageToDelete(null);
              }
            })
            .finally(() => setDeletingDirectMessage(false));
        }}
        onCancel={() => {
          if (deletingDirectMessage) return;
          setDirectMessageToDelete(null);
          setDirectMessageDeleteError(null);
          directMessages.clearError();
        }}
        testID="confirm-delete-dm-message-modal"
      />
      {receivedTransfers.current ? (
        <ReceivedOwnershipTransferModal
          transfer={receivedTransfers.current}
          isResponding={receivedTransfers.isResponding}
          onAccept={() => void receivedTransfers.accept()}
          onReject={() => void receivedTransfers.reject()}
          onPostpone={receivedTransfers.postpone}
        />
      ) : null}
      <LeaveServerModal
        server={leaveServer.server}
        step={leaveServer.step}
        isLeaving={leaveServer.isLeaving}
        error={leaveServer.error}
        onConfirm={() => void leaveServer.confirm()}
        onCancel={leaveServer.close}
        onOpenSettings={serverId => {
          leaveServer.close();
          onOpenServerSettings?.(serverId, 'delete');
        }}
      />
    </Screen>
  );
}
