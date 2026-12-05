import type {AttachmentSendAttempt} from '@discordia/contracts';
import {useCallback, useEffect, useRef, useState} from 'react';

import {
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../../features/server/model/ServerErrors';
import type {
  ChatMessage,
  DirectMessageConversation,
  MessageAuthor,
} from '../../features/server/model/ServerModel';
import type {DirectMessageRepository} from '../../features/home/model/DirectMessageRepository';
import {formatMessageTime} from '../format/messageTime';

const DRAFT_PREFIX = 'draft:';
/** Agrupa los avisos de lectura de una ráfaga de mensajes entrantes. */
export const DIRECT_MESSAGE_READ_DEBOUNCE_MS = 1000;

function recipientFromConversation(
  conversation: DirectMessageConversation | undefined,
): string | null {
  if (!conversation) return null;
  return conversation.username ?? null;
}

/** Une páginas por id y conserva el orden cronológico cuando hay `seq`. */
function mergeMessages(
  current: ChatMessage[],
  incoming: ChatMessage[],
): ChatMessage[] {
  if (current.length === 0) return incoming;
  if (incoming.length === 0) return current;

  const byId = new Map<string, ChatMessage>();
  for (const message of current) byId.set(message.id, message);
  for (const message of incoming) byId.set(message.id, message);
  return [...byId.values()].sort((a, b) => {
    if (a.pending === true) return 1;
    if (b.pending === true) return -1;
    if (a.seq === undefined || b.seq === undefined) return 0;
    return a.seq - b.seq;
  });
}

function replaceMessage(
  messages: ChatMessage[],
  messageId: string,
  patch: Pick<ChatMessage, 'text' | 'editedAt'>,
): ChatMessage[] {
  return messages.map(message =>
    message.id === messageId ? {...message, ...patch} : message,
  );
}

function toPendingMessage(
  id: string,
  text: string,
  conversationId: string,
  currentUser: MessageAuthor,
): ChatMessage {
  return {
    id,
    ...currentUser,
    isCurrentUser: true,
    text,
    time: formatMessageTime(new Date().toISOString()),
    timestamp: Date.now(),
    pending: true,
    conversationId,
  };
}

function withCurrentUserProfile(
  message: ChatMessage,
  currentUser: MessageAuthor,
): ChatMessage {
  return message.isCurrentUser
    ? {
        ...message,
        ...currentUser,
        authorId: message.authorId,
        isCurrentUser: true,
      }
    : message;
}

/** Inserta un confirmado antes del primer mensaje con `seq` mayor o pendiente. */
function insertConfirmedMessage(
  current: ChatMessage[],
  message: ChatMessage,
): ChatMessage[] {
  if (current.some(existing => existing.id === message.id)) {
    return current;
  }
  const index = current.findIndex(
    existing => existing.pending === true || goesAfter(existing, message),
  );
  return index === -1
    ? [...current, message]
    : [...current.slice(0, index), message, ...current.slice(index)];
}

function goesAfter(existing: ChatMessage, message: ChatMessage): boolean {
  return (
    existing.seq !== undefined &&
    message.seq !== undefined &&
    existing.seq > message.seq
  );
}

/** Reemplaza el pendiente propio por el mensaje confirmado del evento. */
function applyCreatedMessage(
  current: ChatMessage[],
  message: ChatMessage,
  currentUser: MessageAuthor,
): ChatMessage[] {
  if (current.some(existing => existing.id === message.id)) {
    return current;
  }
  const resolved = withCurrentUserProfile(message, currentUser);
  const pendingIndex =
    message.isCurrentUser && !message.attachment
      ? current.findIndex(
          existing => existing.pending && existing.text === message.text,
        )
      : -1;
  return insertConfirmedMessage(
    pendingIndex === -1
      ? current
      : current.filter((_, index) => index !== pendingIndex),
    resolved,
  );
}

/** Resuelve el `ack` sin duplicar si el evento en vivo ya insertó el mensaje. */
function resolvePendingMessage(
  current: ChatMessage[],
  pendingId: string,
  message: ChatMessage,
  currentUser: MessageAuthor,
): ChatMessage[] {
  const pendingIndex = current.findIndex(existing => existing.id === pendingId);
  if (current.some(existing => existing.id === message.id)) {
    return pendingIndex === -1
      ? current
      : current.filter(existing => existing.id !== pendingId);
  }
  return insertConfirmedMessage(
    pendingIndex === -1
      ? current
      : current.filter((_, index) => index !== pendingIndex),
    withCurrentUserProfile({...message, isCurrentUser: true}, currentUser),
  );
}

function countConfirmedOwnMessages(
  messages: ChatMessage[],
  text: string,
  authorId: string,
): number {
  return messages.filter(
    message =>
      message.pending !== true &&
      !message.attachment &&
      message.text === text &&
      (message.isCurrentUser === true || message.authorId === authorId),
  ).length;
}

/**
 * Estado de la conversación abierta: borradores, historial, envío y eventos en
 * vivo. El listado de conversaciones lo sigue resolviendo
 * `useDirectMessagesViewModel`; este hook avisa cuando hay que refrescarlo.
 */
export function useDirectMessages(
  messageAuthor: MessageAuthor,
  conversations: DirectMessageConversation[],
  repository: DirectMessageRepository | null,
  onConversationsChanged?: () => void,
) {
  const [activeConversationId, setActiveConversationId] = useState<
    string | null
  >(null);
  const [highlightedMessageId, setHighlightedMessageId] = useState<
    string | null
  >(null);
  // Mismo indicador que en los canales: desde que se elige el resultado hasta que carga su página.
  const [focusingMessage, setFocusingMessage] = useState(false);
  const [focusTick, setFocusTick] = useState(0);
  const focusRequest = useRef<{
    conversationId: string;
    messageId: string;
    seq: number;
  } | null>(null);
  const [directMessageDrafts, setDirectMessageDrafts] = useState<
    Record<string, string>
  >({});
  const [directMessageMessages, setDirectMessageMessages] = useState<
    Record<string, ChatMessage[]>
  >({});
  const [nextBeforeByConversation, setNextBeforeByConversation] = useState<
    Record<string, number | null>
  >({});
  const [loadingOlderByConversation, setLoadingOlderByConversation] = useState<
    Record<string, boolean>
  >({});
  const [error, setError] = useState<string | null>(null);
  const readTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const pendingRead = useRef<{conversationId: string; seq: number} | null>(
    null,
  );
  const pendingSequence = useRef(0);
  const draftVersions = useRef<Record<string, number>>({});
  const messagesRef = useRef(directMessageMessages);
  const activeRepositoryRef = useRef(repository);
  useEffect(() => {
    activeRepositoryRef.current = repository;
    return () => {
      activeRepositoryRef.current = null;
    };
  }, [repository]);
  // Un `message.updated` confirma la edición aunque el `ack` se pierda.
  const confirmedEditsRef = useRef<Set<string>>(new Set());
  const activeDraftUsername = useRef<string | null>(null);

  useEffect(() => {
    messagesRef.current = directMessageMessages;
  });

  const appendMessage = useCallback(
    (conversationId: string, message: ChatMessage) => {
      setDirectMessageMessages(current => ({
        ...current,
        [conversationId]: applyCreatedMessage(
          current[conversationId] ?? [],
          message,
          messageAuthor,
        ),
      }));
    },
    [messageAuthor],
  );

  const markRead = useCallback(
    (conversationId: string, seq: number) => {
      if (!repository) return;
      // El read-state es accesorio: un 429 o un fallo de red no debe cortar
      // la conversación ni quedar como promesa rechazada sin manejar.
      void repository
        .markDirectMessageRead(conversationId, seq)
        .then(() => onConversationsChanged?.())
        .catch(() => undefined);
    },
    [onConversationsChanged, repository],
  );

  const clearPendingRead = useCallback(() => {
    if (readTimer.current) {
      clearTimeout(readTimer.current);
      readTimer.current = null;
    }
    pendingRead.current = null;
  }, []);

  const scheduleRead = useCallback(
    (conversationId: string, seq: number) => {
      pendingRead.current = {conversationId, seq};
      if (readTimer.current) {
        clearTimeout(readTimer.current);
      }
      readTimer.current = setTimeout(() => {
        readTimer.current = null;
        const target = pendingRead.current;
        pendingRead.current = null;
        if (target) {
          markRead(target.conversationId, target.seq);
        }
      }, DIRECT_MESSAGE_READ_DEBOUNCE_MS);
    },
    [markRead],
  );

  useEffect(() => clearPendingRead, [clearPendingRead]);

  useEffect(() => {
    clearPendingRead();
  }, [activeConversationId, clearPendingRead]);

  // El username del borrador activo sobrevive aunque el listado lo reemplace por la
  // conversación real: lo necesita la reconciliación del efecto siguiente.
  useEffect(() => {
    if (!activeConversationId?.startsWith(DRAFT_PREFIX)) {
      activeDraftUsername.current = null;
      return;
    }
    const draft = conversations.find(item => item.id === activeConversationId);
    if (draft?.username) {
      activeDraftUsername.current = draft.username.trim().toLowerCase();
    }
  }, [activeConversationId, conversations]);

  // Un borrador nace con id `draft:<username>` porque el id real lo asigna el servidor
  // al guardar el primer mensaje. Cuando el listado refresca y aparece la conversación
  // real, se traslada lo que ya se mostró y se cambia el id activo sin cerrar el chat.
  useEffect(() => {
    if (!activeConversationId?.startsWith(DRAFT_PREFIX)) return;
    const draftUsername = activeDraftUsername.current;
    if (!draftUsername) return;
    const real = conversations.find(
      item =>
        item.id !== activeConversationId &&
        item.username?.trim().toLowerCase() === draftUsername,
    );
    if (!real) return;

    setDirectMessageMessages(current => {
      const pendingOrSent = current[activeConversationId] ?? [];
      const {[activeConversationId]: _, ...rest} = current;
      if (pendingOrSent.length === 0) return rest;
      return {
        ...rest,
        [real.id]: mergeMessages(rest[real.id] ?? [], pendingOrSent),
      };
    });
    setDirectMessageDrafts(current => {
      const draftText = current[activeConversationId] ?? '';
      const {[activeConversationId]: _, ...rest} = current;
      return draftText
        ? {...rest, [real.id]: rest[real.id] ?? draftText}
        : rest;
    });
    setNextBeforeByConversation(current => {
      const {[activeConversationId]: _, ...rest} = current;
      return rest;
    });
    setActiveConversationId(real.id);
  }, [activeConversationId, conversations]);

  /**
   * Trae la última página al abrir o al reconectar. Se mezcla con lo ya
   * cargado para no perder las páginas viejas que el usuario haya pedido.
   */
  const reloadConversation = useCallback(
    async (conversationId: string) => {
      if (!repository || conversationId.startsWith(DRAFT_PREFIX)) return;

      try {
        const page = await repository.listDirectMessageHistory(conversationId);
        setDirectMessageMessages(current => ({
          ...current,
          [conversationId]: mergeMessages(
            current[conversationId] ?? [],
            page.items,
          ),
        }));
        // Refrescar la última página no cambia el extremo viejo del historial:
        // el cursor de paginación solo se fija en la primera carga.
        setNextBeforeByConversation(current =>
          conversationId in current
            ? current
            : {...current, [conversationId]: page.nextBefore},
        );

        const lastSeq =
          page.nextAfter ?? page.items[page.items.length - 1]?.seq ?? null;
        if (lastSeq !== null) {
          markRead(conversationId, lastSeq);
        }
        setError(null);
      } catch {
        setError('No se pudo cargar la conversación');
      }
    },
    [markRead, repository],
  );

  const loadConversationAround = useCallback(
    async (conversationId: string, messageId: string, seq: number) => {
      if (!repository || conversationId.startsWith(DRAFT_PREFIX)) return;

      try {
        const page = await repository.listDirectMessageHistoryAround(
          conversationId,
          seq,
        );
        setDirectMessageMessages(current => ({
          ...current,
          [conversationId]: mergeMessages(
            current[conversationId] ?? [],
            page.items,
          ),
        }));
        setNextBeforeByConversation(current => ({
          ...current,
          [conversationId]: page.nextBefore,
        }));
        const target = page.items.find(
          message => message.id === messageId || message.seq === seq,
        );
        setHighlightedMessageId(target?.id ?? null);
        setError(null);
      } catch {
        setError('No se pudo abrir el mensaje');
      }
    },
    [repository],
  );

  const focusMessage = useCallback(
    (conversationId: string, messageId: string, seq: number) => {
      if (conversationId.startsWith(DRAFT_PREFIX)) return;
      focusRequest.current = {conversationId, messageId, seq};
      setFocusingMessage(true);
      setActiveConversationId(conversationId);
      setFocusTick(tick => tick + 1);
    },
    [],
  );

  useEffect(() => {
    if (!activeConversationId) return;
    const conversationId = activeConversationId;
    const target =
      focusRequest.current?.conversationId === conversationId
        ? focusRequest.current
        : null;
    if (target) {
      focusRequest.current = null;
      void loadConversationAround(
        conversationId,
        target.messageId,
        target.seq,
      ).finally(() => setFocusingMessage(false));
      return;
    }
    setFocusingMessage(false);
    void (async () => {
      await reloadConversation(conversationId);
    })();
  }, [
    activeConversationId,
    focusTick,
    loadConversationAround,
    reloadConversation,
  ]);

  useEffect(() => {
    if (!highlightedMessageId) return;
    const timer = setTimeout(() => setHighlightedMessageId(null), 3000);
    return () => clearTimeout(timer);
  }, [highlightedMessageId]);

  useEffect(() => {
    if (!activeConversationId || !repository) {
      return;
    }
    return repository.subscribeToDirectMessages(activeConversationId, event => {
      if (event.type === 'created') {
        appendMessage(activeConversationId, event.message);
        // Los mensajes propios no cambian la posición de lectura; los ajenos
        // se agrupan para no mandar un PUT por cada mensaje de una ráfaga.
        if (!event.message.isCurrentUser && event.message.seq !== undefined) {
          scheduleRead(activeConversationId, event.message.seq);
        }
      } else if (event.type === 'updated') {
        confirmedEditsRef.current.add(event.message.id);
        setDirectMessageMessages(current => ({
          ...current,
          [activeConversationId]: replaceMessage(
            current[activeConversationId] ?? [],
            event.message.id,
            {
              text: event.message.text,
              editedAt: event.message.editedAt,
            },
          ),
        }));
      } else if (event.type === 'deleted') {
        setDirectMessageMessages(current => ({
          ...current,
          [activeConversationId]: (current[activeConversationId] ?? []).filter(
            message => message.id !== event.messageId,
          ),
        }));
      }
    });
  }, [activeConversationId, appendMessage, repository, scheduleRead]);

  // Tras una caída no llegan los DM perdidos: la conversación abierta se
  // recupera por REST cuando el socket vuelve a estar listo.
  useEffect(() => {
    if (!repository) return;
    return repository.subscribeToReconnect(() => {
      if (
        !activeConversationId ||
        activeConversationId.startsWith(DRAFT_PREFIX)
      ) {
        return;
      }
      void reloadConversation(activeConversationId);
    });
  }, [activeConversationId, reloadConversation, repository]);

  const loadOlderMessages = useCallback(async () => {
    const conversationId = activeConversationId;
    if (
      !repository ||
      !conversationId ||
      conversationId.startsWith(DRAFT_PREFIX)
    ) {
      return;
    }

    const cursor = nextBeforeByConversation[conversationId];
    if (
      cursor === undefined ||
      cursor === null ||
      loadingOlderByConversation[conversationId]
    ) {
      return;
    }

    setLoadingOlderByConversation(current => ({
      ...current,
      [conversationId]: true,
    }));
    try {
      const page = await repository.listDirectMessageHistory(
        conversationId,
        cursor,
      );
      setDirectMessageMessages(current => ({
        ...current,
        [conversationId]: mergeMessages(
          current[conversationId] ?? [],
          page.items,
        ),
      }));
      setNextBeforeByConversation(current => ({
        ...current,
        [conversationId]: page.nextBefore,
      }));
      setError(null);
    } catch {
      setError('No se pudieron cargar más mensajes');
    } finally {
      setLoadingOlderByConversation(current => ({
        ...current,
        [conversationId]: false,
      }));
    }
  }, [
    activeConversationId,
    loadingOlderByConversation,
    nextBeforeByConversation,
    repository,
  ]);

  const handleChangeDirectMessageDraft = (
    conversationId: string,
    text: string,
  ) => {
    draftVersions.current[conversationId] =
      (draftVersions.current[conversationId] ?? 0) + 1;
    setDirectMessageDrafts(current => ({
      ...current,
      [conversationId]: text,
    }));
  };

  const handleSendDirectMessage = useCallback(
    async (conversationId: string, text: string) => {
      const messageText = text.trim();
      if (!messageText) return;

      const conversation = conversations.find(
        item => item.id === conversationId,
      );
      const recipient = recipientFromConversation(conversation);
      if (!repository) {
        setError('No se pudo enviar el mensaje directo');
        return;
      }
      if (!recipient) {
        setError('No se pudo identificar al destinatario de la conversación');
        return;
      }

      const pendingId = `pending-dm-${conversationId}-${pendingSequence.current++}`;
      const pendingMessage = toPendingMessage(
        pendingId,
        messageText,
        conversationId,
        messageAuthor,
      );
      const previousDraft = directMessageDrafts[conversationId] ?? '';
      const sendVersion = (draftVersions.current[conversationId] ?? 0) + 1;
      draftVersions.current[conversationId] = sendVersion;
      const reconciledBefore = countConfirmedOwnMessages(
        messagesRef.current[conversationId] ?? [],
        messageText,
        messageAuthor.authorId,
      );

      // Optimista: el mensaje aparece atenuado y el draft se libera antes del ack.
      setDirectMessageMessages(current => ({
        ...current,
        [conversationId]: [...(current[conversationId] ?? []), pendingMessage],
      }));
      setDirectMessageDrafts(current => ({
        ...current,
        [conversationId]: '',
      }));

      try {
        const message = await repository.sendDirectMessage(
          recipient,
          messageText,
        );
        // El id real puede diferir del borrador (`draft:<username>`). Se deja el mensaje
        // bajo el id visible para no cerrar el chat; el efecto de reconciliación lo pasa
        // al id real cuando el listado refresca.
        setDirectMessageMessages(current => ({
          ...current,
          [conversationId]: resolvePendingMessage(
            current[conversationId] ?? [],
            pendingId,
            message,
            messageAuthor,
          ),
        }));
        onConversationsChanged?.();
      } catch (sendError) {
        setDirectMessageMessages(current => ({
          ...current,
          [conversationId]: (current[conversationId] ?? []).filter(
            item => item.id !== pendingId,
          ),
        }));
        const reconciled =
          countConfirmedOwnMessages(
            messagesRef.current[conversationId] ?? [],
            messageText,
            messageAuthor.authorId,
          ) > reconciledBefore;
        if (!reconciled) {
          setError(
            sendError instanceof Error
              ? sendError.message
              : 'No se pudo enviar el mensaje directo',
          );
          if (draftVersions.current[conversationId] === sendVersion) {
            setDirectMessageDrafts(current => ({
              ...current,
              [conversationId]: previousDraft,
            }));
          }
        }
        throw sendError;
      }
    },
    [
      conversations,
      directMessageDrafts,
      messageAuthor,
      onConversationsChanged,
      repository,
    ],
  );

  const sendDirectMessageWithAttachment = useCallback(
    async (
      conversationId: string,
      text: string,
      attempt: AttachmentSendAttempt,
    ) => {
      const recipient = recipientFromConversation(
        conversations.find(item => item.id === conversationId),
      );
      if (!recipient || !repository?.sendDirectMessageWithAttachment) {
        throw new Error('El envío de adjuntos no está disponible');
      }

      const draftVersion = draftVersions.current[conversationId] ?? 0;
      const result = await repository.sendDirectMessageWithAttachment(
        recipient,
        text.trim(),
        attempt,
      );
      if (activeRepositoryRef.current !== repository) {
        throw new Error('La sesión de mensajería cambió durante el envío');
      }
      setDirectMessageMessages(current => ({
        ...current,
        [conversationId]: insertConfirmedMessage(
          current[conversationId] ?? [],
          withCurrentUserProfile(
            {...result.message, isCurrentUser: true},
            messageAuthor,
          ),
        ),
      }));
      if ((draftVersions.current[conversationId] ?? 0) === draftVersion) {
        draftVersions.current[conversationId] = draftVersion + 1;
        setDirectMessageDrafts(current =>
          (current[conversationId] ?? '') === text
            ? {...current, [conversationId]: ''}
            : current,
        );
      }
      onConversationsChanged?.();
      return result;
    },
    [conversations, messageAuthor, onConversationsChanged, repository],
  );

  const editDirectMessage = useCallback(
    async (
      conversationId: string,
      messageId: string,
      text: string,
    ): Promise<boolean> => {
      const content = text.trim();
      if (!repository || !content) return false;

      const previous = (messagesRef.current[conversationId] ?? []).find(
        msg => msg.id === messageId,
      );
      if (!previous || previous.text === content) return true;

      const optimisticEditedAt = formatMessageTime(new Date().toISOString());
      confirmedEditsRef.current.delete(messageId);
      setDirectMessageMessages(current => ({
        ...current,
        [conversationId]: replaceMessage(
          current[conversationId] ?? [],
          messageId,
          {
            text: content,
            editedAt: optimisticEditedAt,
          },
        ),
      }));
      setError(null);

      // No se espera la confirmación: el mensaje cambia ya y el request sigue
      // en segundo plano. Si el servidor rechaza, se revierte el texto.
      void repository
        .editDirectMessage(messageId, content)
        .then(() => {
          confirmedEditsRef.current.delete(messageId);
        })
        .catch(editError => {
          const confirmed = confirmedEditsRef.current.delete(messageId);
          if (!confirmed) {
            setDirectMessageMessages(current => {
              const messages = current[conversationId] ?? [];
              const target = messages.find(msg => msg.id === messageId);
              if (!target || target.text !== content) return current;
              return {
                ...current,
                [conversationId]: replaceMessage(messages, messageId, {
                  text: previous.text,
                  editedAt: previous.editedAt,
                }),
              };
            });
          }
          setError(
            editError instanceof MessageEditForbiddenError
              ? editError.message
              : 'No se pudo editar el mensaje directo.',
          );
        });

      return true;
    },
    [repository],
  );

  const deleteDirectMessage = useCallback(
    async (
      conversationId: string,
      messageId: string,
    ): Promise<string | null> => {
      if (!repository) return null;

      try {
        await repository.deleteDirectMessage(messageId);
        setDirectMessageMessages(current => ({
          ...current,
          [conversationId]: (current[conversationId] ?? []).filter(
            msg => msg.id !== messageId,
          ),
        }));
        setError(null);
        return null;
      } catch (deleteError) {
        const message =
          deleteError instanceof MessageDeleteForbiddenError
            ? deleteError.message
            : 'No se pudo eliminar el mensaje directo.';
        setError(message);
        return message;
      }
    },
    [repository],
  );

  const clearError = useCallback(() => setError(null), []);

  const hasOlderMessages = activeConversationId
    ? nextBeforeByConversation[activeConversationId] != null
    : false;
  const loadingOlderMessages = activeConversationId
    ? Boolean(loadingOlderByConversation[activeConversationId])
    : false;

  return {
    activeConversationId,
    setActiveConversationId,
    directMessageDrafts,
    setDirectMessageDrafts,
    directMessageMessages,
    setDirectMessageMessages,
    handleChangeDirectMessageDraft,
    handleSendDirectMessage,
    sendDirectMessageWithAttachment,
    loadOlderMessages,
    hasOlderMessages,
    loadingOlderMessages,
    focusMessage,
    highlightedMessageId,
    focusingMessage,
    editDirectMessage,
    deleteDirectMessage,
    error,
    clearError,
  };
}
