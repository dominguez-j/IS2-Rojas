import {useMessageAuthors} from './useMessageAuthors';
import {useCallback, useEffect, useMemo, useRef, useState} from 'react';

import type {EditableUserProfile} from '@discordia/design-system';
import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';

import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {ReadStateRepository} from '../model/ReadStateRepository';
import type {
  ChatMessage,
  MessageAuthor,
  ServerMember,
} from '../model/ServerModel';
import {
  ADD_REACTIONS_PERMISSION,
  grantsInChannel,
  MANAGE_MESSAGES_PERMISSION,
  flattenMemberGroups,
  grantsPermission,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import type {ConfirmDeleteTarget} from '../view/components/ConfirmDeleteModal';
import {useReportModal} from './useReportModal';
import type {ServerEmoji} from '../../serverEmojis/model/ServerEmojiModel';
import {encodeEmojiShortcodes} from '../../serverEmojis/model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../../serverEmojis/model/ServerEmojiRepository';
import {useServerEmojiCatalog} from '../../serverEmojis/viewmodel/useServerEmojiCatalog';
import {useMessagesViewModel} from './useMessagesViewModel';
import {useServerViewModel} from './useServerViewModel';
import {useUnreadViewModel} from './useUnreadViewModel';

const NO_EMOJIS: readonly ServerEmoji[] = [];
/** Las URLs de lectura de los emojis vencen a la hora: se renuevan antes. */
const EMOJI_CATALOG_REFRESH_MS = 30 * 60 * 1000;

type UseServerWorkspaceViewModelOptions = {
  repository: ServerRepository;
  roleRepository: RoleRepository;
  /** Indicadores de no leídos; sin repository no se muestran. */
  readStateRepository?: ReadStateRepository | null;
  /** Emojis personalizados del servidor activo; sin repository el chat no los ofrece. */
  emojiRepository?: ServerEmojiRepository | null;
  messageAuthor: MessageAuthor;
  profile: EditableUserProfile | null;
  selectedMemberId: string | null;
  selectServerId?: string | string[];
  refreshToken?: string | string[];
  /** Mención nueva fuera del canal abierto. */
  onNewMention?: () => void;
};

/**
 * Coordina el estado que pertenece al workspace de un servidor dentro de Home.
 * Home conserva la navegación global, el perfil y los mensajes directos; este
 * ViewModel concentra servidores, canales, miembros, mensajes y sus modales.
 */
export function useServerWorkspaceViewModel({
  repository,
  roleRepository,
  readStateRepository = null,
  emojiRepository = null,
  messageAuthor,
  profile,
  selectedMemberId,
  selectServerId,
  refreshToken,
  onNewMention,
}: UseServerWorkspaceViewModelOptions) {
  const server = useServerViewModel(repository, roleRepository, profile);
  const report = useReportModal({
    serverId: server.serverDetail?.id ?? '',
    repository,
  });
  const openReportModal = report.open;
  const {catalog: emojiCatalog} = useServerEmojiCatalog(
    emojiRepository,
    server.mode === 'server' ? (server.serverDetail?.id ?? null) : null,
    EMOJI_CATALOG_REFRESH_MS,
  );
  const customEmojis = emojiCatalog?.emojis ?? NO_EMOJIS;
  const encodeEmojis = useCallback(
    (text: string) => encodeEmojiShortcodes(text, customEmojis),
    [customEmojis],
  );
  const messages = useMessagesViewModel(
    repository,
    server.activeChannelId,
    server.mode === 'server',
    messageAuthor,
    encodeEmojis,
  );
  const displayedMessages = useMessageAuthors(
    messages.messages,
    messageAuthor.authorColor,
    server.mode === 'server' && server.activeChannel?.kind !== 'voice',
  );
  const serverIds = useMemo(
    () => server.servers.map(summary => summary.id),
    [server.servers],
  );
  const textChannelIds = useMemo(
    () =>
      (server.serverDetail?.categories ?? []).flatMap(category =>
        category.channels
          .filter(channel => channel.kind !== 'voice')
          .map(channel => channel.id),
      ),
    [server.serverDetail],
  );
  const {
    unreadChannelIds,
    unreadServerIds,
    mentionCountByChannel,
    mentionCountByServer,
    markActiveChannelRead,
    markServerRead,
  } = useUnreadViewModel(readStateRepository, {
    activeChannelId: server.mode === 'server' ? server.activeChannelId : null,
    serverIds,
    channelIds: textChannelIds,
    onNewMention,
  });

  const mentionRoleNames = useMemo(
    () =>
      server.roles
        .filter(role => role.name !== '@everyone')
        .map(role => role.name),
    [server.roles],
  );
  const currentUsername = profile?.username ?? messageAuthor.authorId;
  const currentUserRoleNames = server.currentMember?.roles ?? [];

  // Lo que llega con el canal abierto ya se vio: se vuelve a marcar leído.
  const lastMessageId = messages.messages[messages.messages.length - 1]?.id;
  useEffect(() => {
    if (lastMessageId) markActiveChannelRead();
  }, [lastMessageId, markActiveChannelRead]);

  const servers = useMemo(
    () =>
      server.servers.map(summary => {
        const mentionCount = mentionCountByServer.get(summary.id) ?? 0;
        return {
          ...summary,
          hasUnread: unreadServerIds.has(summary.id),
          hasMention: mentionCount > 0,
          mentionCount,
        };
      }),
    [mentionCountByServer, server.servers, unreadServerIds],
  );
  const serverDetail = useMemo(
    () =>
      server.serverDetail && {
        ...server.serverDetail,
        categories: server.serverDetail.categories.map(category => ({
          ...category,
          channels: category.channels.map(channel => {
            const mentionCount = mentionCountByChannel.get(channel.id) ?? 0;
            return {
              ...channel,
              hasUnread: unreadChannelIds.has(channel.id),
              hasMention: mentionCount > 0,
              mentionCount,
            };
          }),
        })),
      },
    [mentionCountByChannel, server.serverDetail, unreadChannelIds],
  );

  const {
    memberGroups,
    selectServer,
    refreshServerDetail,
    clearError: clearServerError,
    updateCategory,
    deleteCategory,
  } = server;
  const {
    clearError: clearMessagesError,
    editMessage,
    deleteMessage,
    hasOlder,
    loadingOlder,
    loadOlderMessages,
    hasNewer,
    loadingNewer,
    loadNewerMessages,
    reloadLatestMessages,
    focusMessage,
    focusingMessage,
    highlightedMessageId,
  } = messages;

  const [membersVisible, setMembersVisible] = useState(true);
  const [messageToDelete, setMessageToDelete] = useState<ChatMessage | null>(
    null,
  );
  const [messageDeleteError, setMessageDeleteError] = useState<string | null>(
    null,
  );
  const [deletingMessage, setDeletingMessage] = useState(false);
  const [categoryToEdit, setCategoryToEdit] = useState<{
    id: string;
    name: string;
  } | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<ConfirmDeleteTarget | null>(
    null,
  );
  const [deleteCategoryId, setDeleteCategoryId] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [deleting, setDeleting] = useState(false);

  const displayedMemberGroups = useMemo(() => {
    if (!profile?.username) return memberGroups;

    const applyOwnStatus = (member: ServerMember): ServerMember =>
      member.username === profile.username
        ? {
            ...member,
            profileStatus: 'ready',
            name: profile.alias,
            initials: profile.alias.trim().slice(0, 1).toUpperCase(),
            color: profile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
            photo: profile.photo || null,
            avatarCrop: profile.avatarCrop,
            description: profile.description,
            createdAt: profile.createdAt,
            statusText: profile.statusText,
            state: profile.state,
          }
        : member;

    return {
      online: memberGroups.online.map(applyOwnStatus),
      roles: memberGroups.roles.map(group => ({
        ...group,
        members: group.members.map(applyOwnStatus),
      })),
    };
  }, [memberGroups, profile]);

  const selectedMember =
    flattenMemberGroups(displayedMemberGroups).find(
      member => member.id === selectedMemberId,
    ) ?? null;

  /**
   * El propietario siempre puede moderar mensajes y el resto necesita `manage_messages`: es
   * exactamente lo que el backend ya calculó en `myPermissions` del detalle (`administrator`
   * concede todo, y el propietario recibe solo ese código), así que no se re-deriva de los
   * roles en el cliente.
   */
  const canManageMessages = useMemo(
    () =>
      grantsPermission(
        server.serverDetail?.myPermissions,
        MANAGE_MESSAGES_PERMISSION,
      ),
    [server.serverDetail?.myPermissions],
  );

  // Si un override del canal saca `add_reactions`, el botón no debe aparecer: el backend respondería 403.
  const canReact = useMemo(
    () =>
      grantsInChannel(
        server.serverDetail?.myPermissions,
        server.activeChannel,
        ADD_REACTIONS_PERMISSION,
      ),
    [server.serverDetail?.myPermissions, server.activeChannel],
  );

  const appliedSelectServerIdRef = useRef<string | null>(null);
  const appliedRefreshTokenRef = useRef<string | null>(null);
  useEffect(() => {
    const idChanged =
      typeof selectServerId === 'string' &&
      appliedSelectServerIdRef.current !== selectServerId;
    const refreshChanged =
      typeof refreshToken === 'string' &&
      appliedRefreshTokenRef.current !== refreshToken;

    if (!idChanged && !refreshChanged) return;

    if (typeof selectServerId === 'string') {
      appliedSelectServerIdRef.current = selectServerId;
    }
    if (typeof refreshToken === 'string') {
      appliedRefreshTokenRef.current = refreshToken;
    }

    if (idChanged && typeof selectServerId === 'string') {
      selectServer(selectServerId);
    } else {
      void refreshServerDetail();
    }
  }, [refreshToken, selectServerId, refreshServerDetail, selectServer]);

  const clearError = useCallback(() => {
    clearServerError();
    clearMessagesError();
  }, [clearMessagesError, clearServerError]);

  const handleEditCategory = useCallback(
    (category: {id: string; name: string}) => setCategoryToEdit(category),
    [],
  );

  const handleSaveCategory = useCallback(
    async (input: {name?: string}): Promise<void> => {
      if (!categoryToEdit) return;
      await updateCategory(categoryToEdit.id, input);
    },
    [categoryToEdit, updateCategory],
  );

  const handleRequestDeleteCategory = useCallback(
    (category: {id: string; name: string; channelCount: number}) => {
      setDeleteTarget({
        name: category.name,
        channelCount: category.channelCount,
      });
      setDeleteCategoryId(category.id);
    },
    [],
  );

  const clearDeleteError = useCallback(() => setDeleteError(null), []);

  const closeDeleteConfirmation = useCallback(() => {
    setDeleteTarget(null);
    setDeleteCategoryId(null);
    setDeleteError(null);
    // El motivo del fallo ya lo mostró el modal; sin esto quedaría el error
    // del view model y el toast global lo repetiría al cerrar.
    clearError();
  }, [clearError]);

  const confirmDelete = useCallback(async () => {
    if (!deleteCategoryId) return;

    setDeleting(true);
    setDeleteError(null);
    try {
      const deleted = await deleteCategory(deleteCategoryId);
      if (deleted) {
        closeDeleteConfirmation();
      } else {
        setDeleteError('No se pudo eliminar la categoría. Intentá nuevamente.');
      }
    } finally {
      setDeleting(false);
    }
  }, [closeDeleteConfirmation, deleteCategory, deleteCategoryId]);

  /** Cierra la edición al instante; si el backend rechaza, el ViewModel revierte y muestra el error. */
  const handleEditMessage = useCallback(
    async (message: ChatMessage, text: string): Promise<boolean> =>
      (await editMessage(message.id, text)) === null,
    [editMessage],
  );

  // Eliminar no se deshace: el menú pide confirmación antes de mandar el frame.
  const handleRequestDeleteMessage = useCallback((message: ChatMessage) => {
    setMessageToDelete(message);
    setMessageDeleteError(null);
  }, []);

  // Reportar un mensaje ajeno: abre el modal con el extracto como contexto.
  const handleRequestReportMessage = useCallback(
    (message: ChatMessage) => {
      const excerpt =
        message.text.length > 200
          ? `${message.text.slice(0, 200)}…`
          : message.text;
      openReportModal({
        targetType: 'message',
        targetRef: message.id,
        channelId: server.activeChannelId ?? undefined,
        context: `${message.authorName}: ${excerpt}`,
        label: `el mensaje de ${message.authorName}`,
      });
    },
    [openReportModal, server.activeChannelId],
  );

  // Reportar a un miembro desde su perfil público. Mismo modal que el menú de
  // miembros de ajustes, pero accesible para cualquier miembro del servidor.
  const handleRequestReportMember = useCallback(
    (member: ServerMember) => {
      if (!member.username) return;
      openReportModal({
        targetType: 'user',
        targetRef: member.username,
        label: `@${member.username}`,
      });
    },
    [openReportModal],
  );

  const clearMessageDeleteError = useCallback(
    () => setMessageDeleteError(null),
    [],
  );

  const closeMessageDeleteConfirmation = useCallback(() => {
    setMessageToDelete(null);
    setMessageDeleteError(null);
    // El error ya se mostró en el modal; sin esto el toast global lo repetiría.
    clearMessagesError();
  }, [clearMessagesError]);

  const confirmMessageDelete = useCallback(async () => {
    if (!messageToDelete) return;

    setDeletingMessage(true);
    setMessageDeleteError(null);
    try {
      const failure = await deleteMessage(messageToDelete.id);
      if (failure === null) {
        setMessageToDelete(null);
      } else {
        setMessageDeleteError(failure);
      }
    } finally {
      setDeletingMessage(false);
    }
  }, [deleteMessage, messageToDelete]);

  return {
    ...server,
    servers,
    serverDetail,
    markServerRead,
    error: server.error ?? messages.error,
    clearError,
    messages: displayedMessages,
    loadingHistory: messages.loadingHistory,
    hasOlder,
    loadingOlder,
    loadOlderMessages,
    messageWindowOffset: messages.messageWindowOffset,
    hasNewer,
    loadingNewer,
    loadNewerMessages,
    reloadLatestMessages,
    focusMessage,
    focusingMessage,
    highlightedMessageId,
    draft: messages.draft,
    setDraft: messages.setDraft,
    sendMessage: messages.sendMessage,
    sendMessageWithAttachment: messages.sendMessageWithAttachment,
    displayedMemberGroups,
    mentionRoleNames,
    currentUsername,
    currentUserRoleNames,
    selectedMember,
    canManageMessages,
    canReact,
    toggleReaction: messages.toggleReaction,
    customEmojis,
    membersVisible,
    setMembersVisible,
    handleEditMessage,
    messageToDelete,
    messageDeleteError,
    clearMessageDeleteError,
    deletingMessage,
    handleRequestDeleteMessage,
    closeMessageDeleteConfirmation,
    confirmMessageDelete,
    handleRequestReportMessage,
    handleRequestReportMember,
    reportTarget: report.target,
    reportReason: report.reason,
    reportSetReason: report.setReason,
    reportSubmitting: report.submitting,
    reportError: report.error,
    reportSubmit: report.submit,
    reportClose: report.close,
    categoryToEdit,
    cancelCategoryEdit: () => setCategoryToEdit(null),
    finishCategoryEdit: () => setCategoryToEdit(null),
    handleEditCategory,
    handleSaveCategory,
    deleteTarget,
    deleteError,
    clearDeleteError,
    deleting,
    handleRequestDeleteCategory,
    closeDeleteConfirmation,
    confirmDelete,
  };
}
