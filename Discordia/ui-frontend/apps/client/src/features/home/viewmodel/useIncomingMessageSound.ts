import {useCallback, useEffect, useRef} from 'react';

import {useUiSound} from '../../../shared/hooks/useUiSound';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';

/** Una ráfaga de mensajes suena una sola vez. */
export const MESSAGE_SOUND_COOLDOWN_MS = 1500;

/**
 * Suena con los DMs de otras personas y con las menciones. No suena si la
 * conversación ya está abierta ni en "No molestar". Devuelve el aviso para
 * las menciones, que se detectan en el workspace del servidor.
 */
export function useIncomingMessageSound({
  repository,
  openConversationId,
  doNotDisturb,
}: {
  repository: DirectMessageRepository | null;
  /** DM que el usuario está mirando; `null` si está en un servidor o en inicio. */
  openConversationId: string | null;
  doNotDisturb: boolean;
}) {
  const play = useUiSound('message');
  const lastPlayedAt = useRef(0);
  const state = useRef({openConversationId, doNotDisturb});
  useEffect(() => {
    state.current = {openConversationId, doNotDisturb};
  });

  const notify = useCallback(() => {
    if (state.current.doNotDisturb) return;
    const now = Date.now();
    if (now - lastPlayedAt.current < MESSAGE_SOUND_COOLDOWN_MS) return;
    lastPlayedAt.current = now;
    play();
  }, [play]);

  useEffect(() => {
    if (!repository) return;
    return repository.subscribeToIncomingDirectMessages(conversationId => {
      if (conversationId === state.current.openConversationId) return;
      notify();
    });
  }, [repository, notify]);

  return notify;
}
