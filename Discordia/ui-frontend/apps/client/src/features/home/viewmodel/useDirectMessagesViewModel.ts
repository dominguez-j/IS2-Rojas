import {useCallback, useEffect, useRef, useState} from 'react';

import type {DirectMessageConversation} from '../../server/model/ServerModel';
import type {ServerRepository} from '../../server/model/ServerRepository';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';

/** Agrupa los eventos de una ráfaga en un solo refresco del listado. */
const DIRECT_MESSAGES_REFRESH_DEBOUNCE_MS = 300;

/** Lista de conversaciones de mensajes directos del usuario. */
export function useDirectMessagesViewModel(
  repository: Pick<ServerRepository, 'listDirectMessages'>,
  directMessageRepository: DirectMessageRepository | null = null,
) {
  const [directMessages, setDirectMessages] = useState<
    DirectMessageConversation[]
  >([]);
  const [error, setError] = useState<string | null>(null);
  const refreshTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const refresh = useCallback(async () => {
    try {
      const list = directMessageRepository
        ? await directMessageRepository.listDirectMessages()
        : await repository.listDirectMessages();
      setDirectMessages(list);
      setError(null);
    } catch {
      setError('No se pudieron cargar los mensajes directos');
    }
  }, [directMessageRepository, repository]);

  const refreshSoon = useCallback(() => {
    if (refreshTimer.current) {
      clearTimeout(refreshTimer.current);
    }
    refreshTimer.current = setTimeout(() => {
      refreshTimer.current = null;
      void refresh();
    }, DIRECT_MESSAGES_REFRESH_DEBOUNCE_MS);
  }, [refresh]);

  useEffect(
    () => () => {
      if (refreshTimer.current) {
        clearTimeout(refreshTimer.current);
        refreshTimer.current = null;
      }
    },
    [],
  );

  useEffect(() => {
    let cancelled = false;

    (async () => {
      try {
        const list = directMessageRepository
          ? await directMessageRepository.listDirectMessages()
          : await repository.listDirectMessages();
        if (!cancelled) setDirectMessages(list);
      } catch {
        if (!cancelled) setError('No se pudieron cargar los mensajes directos');
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [directMessageRepository, repository]);

  useEffect(() => {
    if (!directMessageRepository) return;
    return directMessageRepository.subscribeToAllDirectMessages(() => {
      refreshSoon();
    });
  }, [directMessageRepository, refreshSoon]);

  // Tras una caída, el WebSocket no reenvía los DM perdidos: el listado y sus
  // no leídos se recuperan por REST.
  useEffect(() => {
    if (!directMessageRepository) return;
    return directMessageRepository.subscribeToReconnect(() => {
      void refresh();
    });
  }, [directMessageRepository, refresh]);

  const clearError = useCallback(() => {
    setError(null);
  }, []);

  return {directMessages, error, clearError, refresh, refreshSoon};
}
