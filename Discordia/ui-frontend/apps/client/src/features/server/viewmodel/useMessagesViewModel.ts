import type {AttachmentSendAttempt} from '@discordia/contracts';
import {
  emptyMessageMeta,
  messageWindowFor,
  updateMessageWindow,
} from '../model/MessageWindow';
import type {SetStateAction} from 'react';
import {
  CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
  CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
} from '../../../shared/cache/channelMessageLimits';
import {useCallback, useEffect, useMemo, useRef, useState} from 'react';

import {formatMessageTime} from '../../../shared/format/messageTime';

import {
  MessageHistoryUnavailableError,
  MessageBlockedError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../model/ServerErrors';
import type {
  ChannelMessageEvent,
  ChatMessage,
  MessageAuthor,
  MessagePage,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

const keepText = (text: string) => text;

/**
 * Estado del chat del canal activo: historial paginado (REST), eventos en vivo
 * (WebSocket), borrador, envío optimista y errores. `active` refleja si la
 * pantalla está en modo servidor; con `channelId` nulo la lista se limpia.
 * `encodeText` transforma el texto que escribió el usuario en el que viaja
 * (p. ej. `:nombre:` → token del emoji personalizado) al enviar y al editar.
 */
export function useMessagesViewModel(
  repository: ServerRepository,
  channelId: string | null,
  active: boolean,
  currentUser?: MessageAuthor,
  encodeText: (text: string) => string = keepText,
) {
  const messageWindow = useMemo(
    () => messageWindowFor(repository, channelId),
    [repository, channelId],
  );
  const messages = messageWindow.value.items;
  const setMessages = useCallback(
    (update: SetStateAction<ChatMessage[]>) =>
      updateMessageWindow(messageWindow, update),
    [messageWindow],
  );
  const nextBefore = messageWindow.value.meta?.nextBefore ?? null;
  const setNextBefore = useCallback(
    (cursor: number | null) => {
      const current = messageWindow.value;
      messageWindow.publish(
        current.items,
        {...(current.meta ?? emptyMessageMeta()), nextBefore: cursor},
        current.offset,
        current.total,
      );
    },
    [messageWindow],
  );
  useEffect(
    () => (active && channelId ? messageWindow.retain() : undefined),
    [active, channelId, messageWindow],
  );
  const [draft, setDraftState] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [loadingOlder, setLoadingOlder] = useState(false);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [historyScope, setHistoryScope] = useState<{
    repository: ServerRepository;
    channelId: string;
  } | null>(null);
  const loadedScopeRef = useRef<typeof historyScope>(null);
  const activeRepositoryRef = useRef<ServerRepository | null>(repository);
  useEffect(() => {
    activeRepositoryRef.current = repository;
    return () => {
      activeRepositoryRef.current = null;
    };
  }, [repository]);
  const pendingSequence = useRef(0);
  const [localExhausted, setLocalExhausted] = useState(false);
  const olderRequestRef = useRef<object | null>(null);
  const requestedWindow = useRef(CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE);
  const reloadRecent = useRef<(() => Promise<unknown>) | null>(null);
  // Es una lectura sincrónica y pura. El canal nuevo tiene contenido antes
  // de que los efectos puedan iniciar la lectura de disco o la consulta HTTP.
  const memoryPage = useMemo(
    () =>
      active && channelId && !repository.messageWindow?.(channelId)
        ? (repository.peekMessages?.(channelId) ?? null)
        : null,
    [active, channelId, repository],
  );
  const [loadingNewer, setLoadingNewer] = useState(false);
  const [highlightedMessageId, setHighlightedMessageId] = useState<
    string | null
  >(null);
  // Desde que se elige un resultado de búsqueda hasta que su página está cargada: sin esto la
  // lista seguía mostrando el canal anterior o los recientes y no se notaba que se estaba yendo.
  const [focusingMessage, setFocusingMessage] = useState(false);
  const focusRequest = useRef<{
    channelId: string;
    messageId: string;
    seq: number;
  } | null>(null);
  const [focusTick, setFocusTick] = useState(0);
  const viewingSearchResult = useRef(false);

  // El perfil propio puede llegar después del historial: una ref evita
  // recargar y re-suscribir cuando cambia.
  const currentUserRef = useRef(currentUser);
  useEffect(() => {
    currentUserRef.current = currentUser;
  });

  // Última lista confirmada, para decidir si un `ack` perdido corresponde a un
  // mensaje que el evento en vivo ya insertó.
  const messagesRef = useRef<ChatMessage[]>([]);
  useEffect(() => {
    messagesRef.current = messages;
  });

  // Un `message.updated` confirma la edición aunque el `ack` se pierda. Si el
  // request falla después, no hay que revertir un cambio que el servidor ya
  // aplicó y difundió.
  const confirmedEditsRef = useRef<Set<string>>(new Set());

  // El canal realmente montado. Un `ack` o una página que resuelven tarde no
  // deben contaminar el canal nuevo.
  const activeChannelRef = useRef<string | null>(active ? channelId : null);
  useEffect(() => {
    activeChannelRef.current = active ? channelId : null;
  }, [active, channelId]);

  // Permite restaurar el draft de un envío fallido solo si el usuario no
  // escribió nada nuevo mientras el mensaje estaba en vuelo.
  const draftVersionRef = useRef(0);
  const setDraft = useCallback((value: string) => {
    draftVersionRef.current += 1;
    setDraftState(value);
  }, []);

  const focusMessage = useCallback(
    (channelId: string, messageId: string, seq: number) => {
      focusRequest.current = {channelId, messageId, seq};
      setFocusingMessage(true);
      setFocusTick(tick => tick + 1);
    },
    [],
  );

  useEffect(() => {
    if (!highlightedMessageId) return;
    const timer = setTimeout(() => setHighlightedMessageId(null), 3000);
    return () => clearTimeout(timer);
  }, [highlightedMessageId]);

  useEffect(() => {
    if (!active || !channelId) return;
    let cancelled = false;
    let unsubscribe: (() => void) | null = null;
    const focus =
      focusRequest.current?.channelId === channelId
        ? focusRequest.current
        : null;
    if (focus) {
      focusRequest.current = null;
    } else {
      setFocusingMessage(false);
    }

    const load = async (readCached = true, target: typeof focus = null) => {
      const previous = loadedScopeRef.current;
      const changed =
        previous?.repository !== repository || previous.channelId !== channelId;
      const scope = {repository, channelId};
      loadedScopeRef.current = scope;
      setHistoryScope(scope);
      olderRequestRef.current = null;
      const resident = messageWindow.value.meta
        ? {
            items: messageWindow.value.items,
            nextBefore: messageWindow.value.meta.nextBefore,
          }
        : memoryPage;
      if (changed) {
        requestedWindow.current = Math.max(
          resident?.items.length ?? 0,
          CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
        );
        setMessages(resident?.items ?? []);
        setNextBefore(resident?.nextBefore ?? null);
      }
      setLoadingHistory(true);
      setLoadingOlder(false);
      setLoadingNewer(false);
      setHighlightedMessageId(null);
      setLocalExhausted(false);
      setError(null);
      let remoteApplied = false;
      // Con RAM disponible no se leen cien mensajes automáticamente. Disco se
      // consulta al pedir historia anterior. En frío corre en paralelo con HTTP.
      if (readCached && !target && !resident && repository.getCachedMessages) {
        void repository
          .getCachedMessages(channelId)
          .then(cached => {
            if (
              cancelled ||
              remoteApplied ||
              !cached ||
              loadedScopeRef.current !== scope
            )
              return;
            const window = recentPage(
              cached,
              CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
            );
            setMessages(current => reconcileMessages(current, window.items));
            setNextBefore(window.nextBefore);
          })
          .catch(() => undefined);
      }
      try {
        let page = target
          ? await repository.listMessagesAround(channelId, target.seq)
          : await repository.listMessages(channelId);
        if (cancelled || loadedScopeRef.current !== scope) return false;
        // Si se amplió la vista desde disco mientras llegaba la primera página,
        // se completa esa ventana remota antes de reemplazarla, sin recortarla.
        while (
          !target &&
          page.items.length < requestedWindow.current &&
          page.nextBefore !== null
        ) {
          if (
            requestedWindow.current <=
            CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE
          )
            break;
          const cursor = page.nextBefore;
          const older = await repository.listMessages(channelId, cursor);
          if (cancelled || loadedScopeRef.current !== scope) return false;
          page = {
            ...page,
            items: prependUnique(page.items, older.items),
            nextBefore: older.nextBefore,
          };
          if (older.items.length === 0 || older.nextBefore === cursor) break;
        }
        remoteApplied = true;
        const window = recentPage(page, requestedWindow.current);
        viewingSearchResult.current = Boolean(target);
        messageWindow.publish(
          reconcileMessages(messageWindow.value.items, window.items),
          {
            nextBefore: window.nextBefore,
            nextAfter: window.nextAfter,
            latestKnownSeq: window.items.at(-1)?.seq ?? 0,
            hasNewer: Boolean(target && page.hasNewer),
          },
          0,
          window.items.length,
        );
        if (target) {
          setHighlightedMessageId(
            window.items.find(
              item => item.id === target.messageId || item.seq === target.seq,
            )?.id ?? null,
          );
        }
        setLocalExhausted(false);
        return true;
      } catch (error) {
        if (cancelled || loadedScopeRef.current !== scope) return false;
        if (error instanceof MessageHistoryUnavailableError) {
          remoteApplied = true;
          setMessages([]);
          setNextBefore(null);
          setError(error.message);
          return false;
        }
        setError('No se pudieron cargar los mensajes');
        return true;
      } finally {
        if (!cancelled && loadedScopeRef.current === scope) {
          setLoadingHistory(false);
          if (target) setFocusingMessage(false);
        }
      }
    };

    reloadRecent.current = () => load(false);
    const applyEvent = (event: ChannelMessageEvent) => {
      if (
        cancelled ||
        activeChannelRef.current !== channelId ||
        activeRepositoryRef.current !== repository
      )
        return;

      if (event.type === 'created') {
        // Mientras se mira un tramo viejo, los mensajes nuevos no se mezclan con
        // la ventana: quedaría un hueco hasta la última página. Se recargan al
        // volver a lo más reciente.
        if (messageWindow.value.meta?.hasNewer) return;
        setMessages(current =>
          applyCreatedMessage(current, event.message, currentUserRef.current),
        );
      } else if (event.type === 'updated') {
        confirmedEditsRef.current.add(event.message.id);
        setMessages(current =>
          replaceContent(current, event.message.id, {
            text: event.message.text,
            editedAt: event.message.editedAt,
            mentions: event.message.mentions,
          }),
        );
      } else if (event.type === 'deleted') {
        setMessages(current =>
          current.filter(message => message.id !== event.messageId),
        );
      } else if (event.type === 'reaction') {
        setMessages(current =>
          replaceReaction(current, event.messageId, event.reaction),
        );
      } else {
        // El delta de reconexión superó el tope: recargar la página por REST y
        // rearmar el `afterSeq` de la suscripción.
        unsubscribe?.();
        void load(false).then(allowed => {
          if (!cancelled && allowed) connect();
        });
      }
    };

    const connect = () => {
      unsubscribe = repository.subscribeToMessages(channelId, applyEvent);
    };

    void load(true, focus).then(allowed => {
      if (!cancelled && allowed) connect();
    });

    return () => {
      cancelled = true;
      reloadRecent.current = null;
      unsubscribe?.();
    };
  }, [
    active,
    channelId,
    repository,
    focusTick,
    memoryPage,
    messageWindow,
    setMessages,
    setNextBefore,
  ]);

  const clearError = useCallback(() => {
    setError(null);
  }, []);

  const loadMessageWindow = useCallback(
    async (direction: 'older' | 'newer') => {
      const meta = messageWindow.value.meta ?? emptyMessageMeta();
      const cursor =
        direction === 'older'
          ? nextBefore
          : (messageWindow.value.items.at(-1)?.seq ?? meta.nextAfter);
      if (
        !active ||
        !channelId ||
        cursor === null ||
        loadingOlder ||
        loadingNewer ||
        olderRequestRef.current
      )
        return;
      if (
        (direction === 'older' && loadingHistory && localExhausted) ||
        (direction === 'newer' && !meta.hasNewer)
      )
        return;
      const requestedChannel = channelId;
      const scope = loadedScopeRef.current;
      const request = {};
      const current = () =>
        activeChannelRef.current === requestedChannel &&
        activeRepositoryRef.current === repository &&
        loadedScopeRef.current === scope;
      olderRequestRef.current = request;
      const setLoading =
        direction === 'older' ? setLoadingOlder : setLoadingNewer;
      setLoading(true);
      const remotePage = !loadingHistory
        ? direction === 'newer' && viewingSearchResult.current
          ? repository.listMessagesAfter(requestedChannel, cursor)
          : repository.listMessages(requestedChannel, cursor, {
              direction,
              limit: CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
            })
        : null;
      const remote = remotePage?.then(
        page => ({status: 'success' as const, page}),
        error => ({status: 'error' as const, error}),
      );
      try {
        const cached = await repository
          .getCachedMessages?.(requestedChannel, cursor, direction)
          .catch(() => null);
        if (!current()) return;
        if (cached && cached.items.length > 0) {
          const batch =
            direction === 'older'
              ? cached.items.slice(-CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE)
              : cached.items.slice(0, CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE);
          requestedWindow.current = Math.min(
            CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
            Math.max(
              requestedWindow.current,
              messagesRef.current.length +
                batch.filter(
                  item =>
                    !messagesRef.current.some(
                      message => message.id === item.id,
                    ),
                ).length,
            ),
          );
          setMessages(previous =>
            direction === 'older'
              ? prependUnique(previous, batch)
              : appendUnique(previous, batch),
          );
          if (direction === 'older')
            setNextBefore(
              batch.length < cached.items.length
                ? (batch[0]?.seq ?? cached.nextBefore)
                : cached.nextBefore,
            );
        } else setLocalExhausted(true);
        if (!remote) return;
        const outcome = await remote;
        if (!current()) return;
        if (outcome.status === 'error') throw outcome.error;
        const page = outcome.page;
        setMessages(previous =>
          mergeAuthoritative(previous, page.items, cursor, direction),
        );
        if (direction === 'older') setNextBefore(page.nextBefore);
        else {
          const snapshot = messageWindow.value;
          const latest = snapshot.meta?.latestKnownSeq ?? 0;
          const newerArrived =
            latest > Math.max(meta.latestKnownSeq, page.items.at(-1)?.seq ?? 0);
          const fullBatch =
            page.hasNewer ??
            page.items.length >= CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE;
          messageWindow.publish(
            snapshot.items,
            {
              ...(snapshot.meta ?? emptyMessageMeta()),
              latestKnownSeq:
                !fullBatch && !newerArrived
                  ? (snapshot.items.filter(message => !message.pending).at(-1)
                      ?.seq ?? latest)
                  : latest,
              hasNewer: fullBatch || newerArrived,
            },
            snapshot.offset,
            snapshot.total,
          );
        }
      } catch (error) {
        if (current()) {
          if (error instanceof MessageHistoryUnavailableError) {
            setMessages([]);
            setNextBefore(null);
          }
          setError(
            error instanceof MessageHistoryUnavailableError
              ? error.message
              : 'No se pudieron cargar los mensajes anteriores',
          );
        }
      } finally {
        if (olderRequestRef.current === request) olderRequestRef.current = null;
        if (current()) setLoading(false);
      }
    },
    [
      active,
      channelId,
      localExhausted,
      loadingHistory,
      loadingOlder,
      loadingNewer,
      messageWindow,
      nextBefore,
      repository,
      setMessages,
      setNextBefore,
    ],
  );
  const loadOlderMessages = useCallback(
    () => loadMessageWindow('older'),
    [loadMessageWindow],
  );
  const loadNewerMessages = useCallback(
    () => loadMessageWindow('newer'),
    [loadMessageWindow],
  );

  const reloadLatestMessages = useCallback(async () => {
    await reloadRecent.current?.();
  }, []);

  const sendMessage = useCallback(async () => {
    const typed = draft.trim();
    const text = encodeText(typed);
    const targetChannel = channelId;
    if (!typed || !targetChannel) return;

    const wasReadingHistory = messageWindow.value.meta?.hasNewer ?? false;
    const pendingId = `pending-${targetChannel}-${pendingSequence.current++}`;
    const pendingMessage = toPendingMessage(pendingId, text, currentUser);
    const reconciledBefore = countConfirmedOwnMessages(
      messagesRef.current,
      text,
      pendingMessage.authorId,
    );

    // El contador sube también al vaciar por envío: si mientras tanto hubo
    // otro envío o tipeo, un fallo no debe pisar el draft actual.
    draftVersionRef.current += 1;
    const sendVersion = draftVersionRef.current;

    // Optimista: el mensaje aparece al instante y el draft se libera antes del
    // viaje de ida y vuelta.
    setDraftState('');
    setMessages(current => [...current, pendingMessage]);

    try {
      const message = await repository.sendMessage(targetChannel, text);
      if (
        activeChannelRef.current !== targetChannel ||
        activeRepositoryRef.current !== repository
      )
        return;
      setMessages(current =>
        resolvePendingMessage(current, pendingId, message, currentUser),
      );
      if (wasReadingHistory) void reloadRecent.current?.();
    } catch (cause) {
      if (
        activeChannelRef.current !== targetChannel ||
        activeRepositoryRef.current !== repository
      )
        return;
      // El `message.created` pudo reemplazar el temporal y perderse el `ack`:
      // el mensaje ya está en pantalla, así que no es un fallo.
      if (
        countConfirmedOwnMessages(
          messagesRef.current,
          text,
          pendingMessage.authorId,
        ) > reconciledBefore
      ) {
        return;
      }
      setMessages(current => current.filter(msg => msg.id !== pendingId));
      // La palabra prohibida es un caso esperado de la moderación, no un fallo de
      // transporte: se muestra el motivo y se restaura el borrador para editarlo.
      setError(
        cause instanceof MessageBlockedError
          ? cause.message
          : 'No se pudo enviar el mensaje.',
      );
      if (draftVersionRef.current === sendVersion) {
        setDraftState(typed);
      }
    }
  }, [
    channelId,
    currentUser,
    draft,
    encodeText,
    repository,
    setMessages,
    messageWindow,
  ]);

  const sendMessageWithAttachment = useCallback(
    async (attempt: AttachmentSendAttempt) => {
      const targetChannel = channelId;
      if (!targetChannel || !repository.sendMessageWithAttachment) {
        throw new Error('El envío de adjuntos no está disponible');
      }
      const draftVersion = draftVersionRef.current;
      const wasReadingHistory = messageWindow.value.meta?.hasNewer ?? false;
      const result = await repository.sendMessageWithAttachment(
        targetChannel,
        encodeText(draft.trim()),
        attempt,
      );
      if (activeRepositoryRef.current !== repository) {
        throw new Error('La sesión de mensajería cambió durante el envío');
      }
      if (activeChannelRef.current === targetChannel) {
        setMessages(current =>
          insertConfirmedMessage(
            current,
            withCurrentUserProfile(
              {...result.message, isCurrentUser: true},
              currentUser,
            ),
          ),
        );
        if (draftVersionRef.current === draftVersion) {
          draftVersionRef.current += 1;
          setDraftState(current => (current === draft ? '' : current));
        }
        if (wasReadingHistory) void reloadRecent.current?.();
      }
      return result;
    },
    [
      channelId,
      currentUser,
      draft,
      encodeText,
      messageWindow,
      repository,
      setMessages,
    ],
  );

  /**
   * Edita el mensaje de forma optimista: el texto cambia antes de que llegue
   * el `ack` o el `message.updated`. Si el servidor rechaza el cambio, se
   * revierte al contenido anterior y se muestra el motivo.
   */
  const editMessage = useCallback(
    async (messageId: string, text: string): Promise<string | null> => {
      const targetChannel = channelId;
      const content = encodeText(text.trim());
      if (!targetChannel || !content) return null;

      const previous = messagesRef.current.find(msg => msg.id === messageId);
      if (!previous || previous.text === content) return null;

      const optimisticEditedAt = formatMessageTime(new Date().toISOString());
      confirmedEditsRef.current.delete(messageId);
      setMessages(current =>
        replaceContent(current, messageId, {
          text: content,
          editedAt: optimisticEditedAt,
        }),
      );

      // No se espera la confirmación: la edición en línea se cierra ya y el
      // request sigue en segundo plano.
      void repository
        .editMessage(targetChannel, messageId, content)
        .then(() => {
          confirmedEditsRef.current.delete(messageId);
        })
        .catch(error => {
          const confirmed = confirmedEditsRef.current.delete(messageId);
          if (
            !confirmed &&
            activeChannelRef.current === targetChannel &&
            activeRepositoryRef.current === repository
          ) {
            setMessages(current =>
              current.map(msg =>
                msg.id === messageId && msg.text === content
                  ? {
                      ...msg,
                      text: previous.text,
                      editedAt: previous.editedAt,
                      mentions: previous.mentions,
                    }
                  : msg,
              ),
            );
          }
          const message =
            error instanceof MessageEditForbiddenError
              ? error.message
              : 'No se pudo editar el mensaje.';
          setError(message);
        });

      return null;
    },
    [channelId, encodeText, repository, setMessages],
  );

  /**
   * Elimina el mensaje y devuelve el motivo del fallo (o `null` si salió bien):
   * la confirmación del workspace necesita saber si puede cerrarse.
   */
  const deleteMessage = useCallback(
    async (messageId: string): Promise<string | null> => {
      if (!channelId) return null;

      const targetChannel = channelId;
      try {
        await repository.deleteMessage(targetChannel, messageId);
        if (
          activeChannelRef.current !== targetChannel ||
          activeRepositoryRef.current !== repository
        )
          return null;
        setMessages(current => current.filter(msg => msg.id !== messageId));
        return null;
      } catch (error) {
        const message =
          error instanceof MessageDeleteForbiddenError
            ? error.message
            : 'No se pudo eliminar el mensaje.';
        setError(message);
        return message;
      }
    },
    [channelId, repository, setMessages],
  );

  const toggleReaction = useCallback(
    async (messageId: string, emoji: string): Promise<void> => {
      const targetChannel = channelId;
      if (!targetChannel) return;

      const previous = messagesRef.current.find(
        message => message.id === messageId,
      )?.reactions;
      setMessages(current =>
        toggleReactionOptimistically(current, messageId, emoji),
      );
      try {
        await repository.toggleReaction(targetChannel, messageId, emoji);
      } catch {
        if (
          activeChannelRef.current !== targetChannel ||
          activeRepositoryRef.current !== repository
        )
          return;
        setMessages(current =>
          current.map(message =>
            message.id === messageId
              ? {...message, reactions: previous}
              : message,
          ),
        );
        setError('No se pudo actualizar la reacción.');
      }
    },
    [channelId, repository, setMessages],
  );

  const visible =
    active &&
    historyScope?.channelId === channelId &&
    historyScope.repository === repository;
  return {
    messages: active
      ? messageWindow.value.meta
        ? messages
        : (memoryPage?.items ?? [])
      : [],
    loadingHistory:
      active && channelId !== null && (!visible || loadingHistory),
    draft,
    setDraft,
    error,
    clearError,
    nextBefore: messageWindow.value.meta
      ? nextBefore
      : (memoryPage?.nextBefore ?? null),
    hasOlder:
      active &&
      (visible
        ? nextBefore !== null && (!loadingHistory || !localExhausted)
        : messageWindow.value.meta
          ? nextBefore !== null
          : memoryPage?.nextBefore !== undefined &&
            memoryPage.nextBefore !== null),
    loadingOlder,
    loadOlderMessages,
    loadNewerMessages,
    hasNewer: messageWindow.value.meta?.hasNewer ?? false,
    messageWindowOffset: messageWindow.value.offset,
    loadingNewer,
    reloadLatestMessages,
    focusMessage,
    focusingMessage,
    highlightedMessageId,
    sendMessage,
    sendMessageWithAttachment,
    editMessage,
    deleteMessage,
    toggleReaction,
  };
}

function replaceReaction(
  current: ChatMessage[],
  messageId: string,
  reaction: NonNullable<ChatMessage['reactions']>[number],
): ChatMessage[] {
  return current.map(message => {
    if (message.id !== messageId) return message;
    const reactions = (message.reactions ?? []).filter(
      currentReaction => currentReaction.emoji !== reaction.emoji,
    );
    return {
      ...message,
      reactions: reaction.count > 0 ? [...reactions, reaction] : reactions,
    };
  });
}

function toggleReactionOptimistically(
  current: ChatMessage[],
  messageId: string,
  emoji: string,
): ChatMessage[] {
  const message = current.find(item => item.id === messageId);
  if (!message) return current;
  const existing = message.reactions?.find(
    reaction => reaction.emoji === emoji,
  );
  const count = Math.max(
    0,
    (existing?.count ?? 0) + (existing?.reactedByMe ? -1 : 1),
  );
  return replaceReaction(current, messageId, {
    emoji,
    count,
    reactedByMe: !existing?.reactedByMe,
  });
}

/** Mensaje local con el perfil propio mientras el servidor confirma el envío. */
function toPendingMessage(
  id: string,
  text: string,
  currentUser?: MessageAuthor,
): ChatMessage {
  return {
    id,
    authorId: currentUser?.authorId ?? 'current-user',
    authorName: currentUser?.authorName ?? 'Usuario',
    authorInitials: currentUser?.authorInitials ?? 'US',
    authorColor: currentUser?.authorColor ?? '#2DD4A8',
    authorPhoto: currentUser?.authorPhoto,
    isCurrentUser: true,
    text,
    time: formatMessageTime(new Date().toISOString()),
    timestamp: Date.now(),
    pending: true,
  };
}

/**
 * Cuenta los mensajes propios confirmados con ese texto. El envío guarda el
 * valor previo: si al fallar el `ack` hay uno más, el `message.created` ya había
 * reemplazado el temporal y no corresponde mostrar error ni reenviar.
 */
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
 * Reemplaza el contenido de un mensaje conservando autor, hora y perfil propio
 * (el evento del servidor no trae el perfil que completó el ViewModel).
 */
function replaceContent(
  current: ChatMessage[],
  messageId: string,
  content: Pick<ChatMessage, 'text' | 'editedAt'> & {
    mentions?: ChatMessage['mentions'];
  },
): ChatMessage[] {
  return current.map(message =>
    message.id === messageId
      ? {
          ...message,
          text: content.text,
          ...(content.editedAt !== undefined
            ? {editedAt: content.editedAt}
            : {}),
          ...(content.mentions !== undefined
            ? {mentions: content.mentions}
            : {}),
        }
      : message,
  );
}

/**
 * Inserta la página anterior delante del historial sin repetir mensajes que ya
 * estaban (el borde entre páginas puede solaparse).
 */
function prependUnique(
  current: ChatMessage[],
  older: ChatMessage[],
): ChatMessage[] {
  const ids = new Set(current.map(message => message.id));
  const missing: ChatMessage[] = [];
  for (const message of older) {
    if (ids.has(message.id)) continue;
    ids.add(message.id);
    missing.push(message);
  }
  return missing.length > 0 ? [...missing, ...current] : current;
}

/**
 * Aplica un `message.created`. Si es un mensaje propio y hay un pendiente con
 * el mismo texto, lo reemplaza (FIFO): el protocolo WS no trae el `nonce` del
 * cliente, así que autor + texto es la correlación posible.
 */
function applyCreatedMessage(
  current: ChatMessage[],
  message: ChatMessage,
  currentUser?: MessageAuthor,
): ChatMessage[] {
  const existing = current.find(item => item.id === message.id);
  if (existing) {
    // El `ack` puede crear el mensaje antes de que llegue el evento y sin las
    // menciones. Cuando el `message.created` llega después, hay que fusionarlas
    // en la fila existente en lugar de descartar el evento.
    const pending = message.isCurrentUser
      ? current.find(item => item.pending && item.text === message.text)
      : null;
    const mentions =
      message.mentions && message.mentions.length > 0
        ? message.mentions
        : existing.mentions;
    return current
      .filter(item => !pending || item.id !== pending.id)
      .map(item =>
        item.id === message.id
          ? {
              ...item,
              text: message.text,
              editedAt: message.editedAt,
              seq: message.seq ?? item.seq,
              mentions,
            }
          : item,
      );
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

/**
 * Reemplaza el temporal por el mensaje confirmado. Si el evento en vivo ya
 * insertó el real, solo se quita el temporal para no duplicar.
 */
function resolvePendingMessage(
  current: ChatMessage[],
  pendingId: string,
  message: ChatMessage,
  currentUser?: MessageAuthor,
): ChatMessage[] {
  const pendingIndex = current.findIndex(existing => existing.id === pendingId);
  if (current.some(existing => existing.id === message.id)) {
    return pendingIndex === -1
      ? current
      : current.filter(existing => existing.id !== pendingId);
  }

  const resolved = withCurrentUserProfile(
    {...message, isCurrentUser: true},
    currentUser,
  );
  return insertConfirmedMessage(
    pendingIndex === -1
      ? current
      : current.filter((_, index) => index !== pendingIndex),
    resolved,
  );
}

/**
 * Inserta un mensaje confirmado en el orden del servidor: antes del primer
 * confirmado con `seq` mayor y siempre antes de los pendientes, que todavía no
 * tienen `seq`. El id repetido se descarta (evento en vivo + `ack`).
 */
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

/** `existing` va después de `message` si su `seq` es mayor. */
function goesAfter(existing: ChatMessage, message: ChatMessage): boolean {
  return (
    existing.seq !== undefined &&
    message.seq !== undefined &&
    existing.seq > message.seq
  );
}

/**
 * Completa el mensaje propio con el perfil real (nombre, iniciales, foto). El
 * `authorId` se conserva: es el username con el que se agrupan los mensajes
 * consecutivos del mismo autor.
 */
function withCurrentUserProfile(
  message: ChatMessage,
  currentUser?: MessageAuthor,
): ChatMessage {
  return message.isCurrentUser && currentUser
    ? {
        ...message,
        ...currentUser,
        authorId: message.authorId,
        isCurrentUser: true,
      }
    : message;
}

/** Acota la ventana inicial sin perder el cursor de los mensajes todavía ocultos. */
function recentPage(page: MessagePage, limit: number): MessagePage {
  const items = page.items.slice(-limit);
  return {
    ...page,
    items,
    nextBefore:
      items.length < page.items.length
        ? (items[0]?.seq ?? page.nextBefore)
        : page.nextBefore,
  };
}

function reconcileMessages(
  current: ChatMessage[],
  incoming: ChatMessage[],
): ChatMessage[] {
  const byId = new Map(current.map(message => [message.id, message]));
  return incoming.map(message => {
    const previous = byId.get(message.id);
    const fields = Object.keys(message) as (keyof ChatMessage)[];
    return previous &&
      Object.keys(previous).length === fields.length &&
      fields.every(field => Object.is(previous[field], message[field]))
      ? previous
      : message;
  });
}

/** Las filas solapadas se actualizan por ID en lugar de duplicarse o desmontarse. */
function prependAuthoritative(
  current: ChatMessage[],
  page: ChatMessage[],
): ChatMessage[] {
  const refreshed = new Map(
    reconcileMessages(current, page).map(message => [message.id, message]),
  );
  const updated = current.map(message => refreshed.get(message.id) ?? message);
  return prependUnique(updated, page);
}

function appendUnique(
  current: ChatMessage[],
  incoming: ChatMessage[],
): ChatMessage[] {
  const ids = new Set(current.map(message => message.id));
  return [...current, ...incoming.filter(message => !ids.has(message.id))];
}

/** Retira filas cacheadas ausentes dentro del rango confirmado y conserva las demás. */
function mergeAuthoritative(
  current: ChatMessage[],
  page: ChatMessage[],
  cursor: number,
  direction: 'older' | 'newer',
): ChatMessage[] {
  const ids = new Set(page.map(message => message.id));
  const first = page[0]?.seq;
  const last = page.at(-1)?.seq;
  const outside = current.filter(message => {
    if (message.seq === undefined || message.pending) return true;
    const covered =
      direction === 'older'
        ? message.seq < cursor && (first === undefined || message.seq >= first)
        : message.seq > cursor && (last === undefined || message.seq <= last);
    return !covered || ids.has(message.id);
  });
  return direction === 'older'
    ? prependAuthoritative(outside, page)
    : appendUnique(
        outside.map(
          message => page.find(item => item.id === message.id) ?? message,
        ),
        page,
      );
}
