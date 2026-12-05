import {useCallback, useEffect, useMemo, useRef, useState} from 'react';

import type {ReadStateRepository} from '../model/ReadStateRepository';

/**
 * Con el canal abierto, cada mensaje nuevo vuelve a marcarlo leído. Se agrupan
 * en un solo pedido porque el gateway limita las rutas de mensajería por IP.
 */
export const MARK_READ_DEBOUNCE_MS = 1000;

type UseUnreadViewModelOptions = {
  /** Mención nueva en un canal que no está abierto (p. ej. para sonar). */
  onNewMention?: () => void;
  /** Canal que el usuario está mirando; `null` fuera del modo servidor. */
  activeChannelId: string | null;
  /** Servidores del usuario: al cambiar (entró o salió de uno) se recarga el estado. */
  serverIds: string[];
  /**
   * Canales de texto del servidor activo: si aparece uno que la carga inicial
   * no conocía (recién creado), el socket recarga los vigilados.
   */
  channelIds: string[];
};

/**
 * Canales y servidores con mensajes que el usuario todavía no vio. El estado
 * inicial viene de messaging-service, los avisos en vivo del WebSocket y el
 * canal abierto se marca leído al entrar y con cada mensaje nuevo. Los fallos
 * se ignoran: el indicador es accesorio y se corrige en la próxima carga.
 */
export function useUnreadViewModel(
  repository: ReadStateRepository | null,
  {
    activeChannelId,
    serverIds,
    channelIds,
    onNewMention,
  }: UseUnreadViewModelOptions,
) {
  const onNewMentionRef = useRef(onNewMention);
  useEffect(() => {
    onNewMentionRef.current = onNewMention;
  });
  // Canal no leído → servidor al que pertenece.
  const [unread, setUnread] = useState<ReadonlyMap<string, string>>(new Map());
  // Canal con mención sin leer → servidor al que pertenece y cantidad de mensajes.
  const [mentions, setMentions] = useState<
    ReadonlyMap<string, {serverId: string; count: number}>
  >(new Map());
  // Evita sumar dos veces la misma mención si el broker la redelivea.
  const seenMentionIds = useRef<Set<string>>(new Set());
  const activeChannelRef = useRef(activeChannelId);
  useEffect(() => {
    activeChannelRef.current = activeChannelId;
  });
  const markTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  // Canales que messaging-service ya vigila; `null` hasta la primera carga.
  const knownChannelIds = useRef<Set<string> | null>(null);

  const clearChannel = useCallback((channelId: string) => {
    setUnread(current => {
      if (!current.has(channelId)) return current;
      const next = new Map(current);
      next.delete(channelId);
      return next;
    });
    setMentions(current => {
      if (!current.has(channelId)) return current;
      const next = new Map(current);
      next.delete(channelId);
      return next;
    });
  }, []);

  // El canal abierto ya se oculta al derivar los conjuntos; la entrada se borra
  // al responder el backend para que no reaparezca al salir del canal.
  const markRead = useCallback(
    (channelId: string) => {
      if (!repository) return;
      void repository
        .markChannelRead(channelId)
        .catch(() => undefined)
        .then(() => clearChannel(channelId));
    },
    [clearChannel, repository],
  );

  const cancelScheduledMark = useCallback(() => {
    if (markTimer.current) {
      clearTimeout(markTimer.current);
      markTimer.current = null;
    }
  }, []);

  const markActiveChannelRead = useCallback(() => {
    const channelId = activeChannelRef.current;
    if (!channelId) return;
    cancelScheduledMark();
    markTimer.current = setTimeout(() => {
      markTimer.current = null;
      markRead(channelId);
    }, MARK_READ_DEBOUNCE_MS);
  }, [cancelScheduledMark, markRead]);

  const load = useCallback(async () => {
    if (!repository) return;
    try {
      const states = await repository.listReadStates();
      knownChannelIds.current = new Set(states.map(state => state.channelId));
      setUnread(
        new Map(
          states
            .filter(
              state =>
                state.hasUnread && state.channelId !== activeChannelRef.current,
            )
            .map(state => [state.channelId, state.serverId]),
        ),
      );
      setMentions(
        new Map(
          states
            .filter(
              state =>
                (state.mentionCount ?? (state.hasMention ? 1 : 0)) > 0 &&
                state.channelId !== activeChannelRef.current,
            )
            .map(state => [
              state.channelId,
              {
                serverId: state.serverId,
                count: state.mentionCount ?? (state.hasMention ? 1 : 0),
              },
            ]),
        ),
      );
    } catch {
      // Sin estado inicial quedan solo los avisos en vivo.
    }
  }, [repository]);

  // Se limpia antes de que responda el backend; si falla, la recarga devuelve
  // los indicadores que de verdad siguen sin leer.
  const markServerRead = useCallback(
    (serverId: string) => {
      if (!repository) return;
      setUnread(current => {
        const next = new Map(
          [...current].filter(
            ([, unreadServerId]) => unreadServerId !== serverId,
          ),
        );
        return next.size === current.size ? current : next;
      });
      setMentions(current => {
        const next = new Map(
          [...current].filter(([, mention]) => mention.serverId !== serverId),
        );
        return next.size === current.size ? current : next;
      });
      void repository.markServerRead(serverId).catch(() => load());
    },
    [load, repository],
  );

  useEffect(() => {
    if (!repository) return;
    void load();
    return repository.subscribeToActivity(({channelId, serverId}) => {
      if (channelId === activeChannelRef.current) {
        markActiveChannelRead();
        return;
      }
      setUnread(current =>
        current.get(channelId) === serverId
          ? current
          : new Map(current).set(channelId, serverId),
      );
    });
  }, [load, markActiveChannelRead, repository]);

  useEffect(() => {
    if (!repository) return;
    return repository.subscribeToMentions(
      ({channelId, serverId, messageId}) => {
        if (channelId === activeChannelRef.current) {
          markActiveChannelRead();
          return;
        }
        if (seenMentionIds.current.has(messageId)) return;
        seenMentionIds.current.add(messageId);
        onNewMentionRef.current?.();
        setMentions(current => {
          const existing = current.get(channelId);
          return new Map(current).set(channelId, {
            serverId,
            count: (existing?.count ?? 0) + 1,
          });
        });
      },
    );
  }, [markActiveChannelRead, repository]);

  useEffect(() => {
    if (!activeChannelId) return;
    cancelScheduledMark();
    markRead(activeChannelId);
  }, [activeChannelId, cancelScheduledMark, markRead]);

  useEffect(() => cancelScheduledMark, [cancelScheduledMark]);

  const serversKey = [...serverIds].sort().join(',');
  const channelsKey = [...channelIds].sort().join(',');
  const loadedServersKey = useRef<string | null>(null);

  useEffect(() => {
    // La primera lista llega con la carga inicial: solo los cambios posteriores recargan.
    if (
      loadedServersKey.current !== null &&
      loadedServersKey.current !== serversKey
    ) {
      repository?.refreshWatchedChannels();
      void load();
    }
    loadedServersKey.current = serversKey;
  }, [load, repository, serversKey]);

  useEffect(() => {
    const known = knownChannelIds.current;
    if (!known || !channelsKey) return;
    const unknown = channelsKey
      .split(',')
      .filter(channelId => !known.has(channelId));
    if (unknown.length === 0) return;
    unknown.forEach(channelId => known.add(channelId));
    repository?.refreshWatchedChannels();
  }, [channelsKey, repository]);

  const {
    unreadChannelIds,
    unreadServerIds,
    mentionChannelIds,
    mentionServerIds,
    mentionCountByChannel,
    mentionCountByServer,
  } = useMemo(() => {
    const visibleUnread = [...unread].filter(
      ([channelId]) => channelId !== activeChannelId,
    );
    const visibleMentions = [...mentions].filter(
      ([channelId]) => channelId !== activeChannelId,
    );
    const countByChannel = new Map(
      visibleMentions.map(([channelId, mention]) => [channelId, mention.count]),
    );
    const countByServer = new Map<string, number>();
    for (const [, mention] of visibleMentions) {
      countByServer.set(
        mention.serverId,
        (countByServer.get(mention.serverId) ?? 0) + mention.count,
      );
    }
    return {
      unreadChannelIds: new Set(visibleUnread.map(([channelId]) => channelId)),
      unreadServerIds: new Set(visibleUnread.map(([, serverId]) => serverId)),
      mentionChannelIds: new Set(
        visibleMentions.map(([channelId]) => channelId),
      ),
      mentionServerIds: new Set(
        visibleMentions.map(([, mention]) => mention.serverId),
      ),
      mentionCountByChannel: countByChannel,
      mentionCountByServer: countByServer,
    };
  }, [activeChannelId, mentions, unread]);

  return {
    unreadChannelIds,
    unreadServerIds,
    mentionChannelIds,
    mentionServerIds,
    mentionCountByChannel,
    mentionCountByServer,
    markActiveChannelRead,
    markServerRead,
  };
}
