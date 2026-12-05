import {
  SlidingWindow,
  type WindowSnapshot,
} from '../../../shared/cache/SlidingWindow';
import {
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
  CHANNEL_MESSAGES_MAX_CACHE_SIZE,
  CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
} from '../../../shared/cache/channelMessageLimits';
import type {ChatMessage} from './ServerModel';

export type MessageWindowMeta = {
  nextBefore: number | null;
  nextAfter: number | null;
  latestKnownSeq: number;
  hasNewer: boolean;
};
export const MESSAGE_WINDOW_LIMITS = {
  MAX_CONTENT_STARTING_SIZE: CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
  MAX_CACHE_SIZE: CHANNEL_MESSAGES_MAX_CACHE_SIZE,
  MAX_CONTENT_SIZE: CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  WINDOW_BATCH_SLIDE: CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
};
export type MessageWindow = SlidingWindow<ChatMessage, MessageWindowMeta>;
export const emptyMessageMeta = (): MessageWindowMeta => ({
  nextBefore: null,
  nextAfter: null,
  latestKnownSeq: 0,
  hasNewer: false,
});
export function createMessageWindow(
  initial?: WindowSnapshot<ChatMessage, MessageWindowMeta>,
): MessageWindow {
  return new SlidingWindow(
    MESSAGE_WINDOW_LIMITS,
    message => message.id,
    (a, b) => {
      const keys = Object.keys(a) as (keyof ChatMessage)[];
      return (
        keys.length === Object.keys(b).length &&
        keys.every(key => Object.is(a[key], b[key]))
      );
    },
    initial,
  );
}

const fallbackWindows = new WeakMap<object, Map<string, MessageWindow>>();
export function messageWindowFor(
  repository: {messageWindow?(channelId: string): MessageWindow | undefined},
  channelId: string | null,
): MessageWindow {
  if (channelId) {
    const provided = repository.messageWindow?.(channelId);
    if (provided) return provided;
  }
  let windows = fallbackWindows.get(repository);
  if (!windows) {
    windows = new Map();
    fallbackWindows.set(repository, windows);
  }
  const key = channelId ?? '';
  let window = windows.get(key);
  if (!window) {
    window = createMessageWindow();
    windows.set(key, window);
  }
  return window;
}

/** Actualiza datos y cursores atómicamente, reteniendo el extremo de la dirección solicitada. */
export function updateMessageWindow(
  window: MessageWindow,
  update: ChatMessage[] | ((current: ChatMessage[]) => ChatMessage[]),
): void {
  const current = window.value;
  const proposed =
    typeof update === 'function' ? update(current.items) : update;
  const meta = current.meta ?? emptyMessageMeta();
  const first = proposed[0]?.seq;
  const wasFirst = current.items[0]?.seq;
  const prepended =
    first !== undefined && wasFirst !== undefined && first < wasFirst;
  const overflow = Math.max(
    0,
    proposed.length - CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
  );
  const items = prepended
    ? proposed.slice(0, CHANNEL_MESSAGES_MAX_CONTENT_SIZE)
    : proposed.slice(-CHANNEL_MESSAGES_MAX_CONTENT_SIZE);
  const last =
    items.filter(message => !message.pending).at(-1)?.seq ?? meta.nextAfter;
  const latest = Math.max(
    meta.latestKnownSeq,
    proposed.filter(message => !message.pending).at(-1)?.seq ?? 0,
  );
  window.publish(
    items,
    {
      ...meta,
      nextAfter: last,
      latestKnownSeq: latest,
      // `hasNewer` se conserva: solo lo apagan las cargas explícitas de mensajes
      // nuevos o volver a la última página. Si se recalculara comparando el último
      // `seq` cargado, cualquier actualización (por ejemplo, paginar hacia atrás
      // desde un resultado de búsqueda) lo borraría y dejaría la vista vieja sin
      // forma de volver a lo más reciente.
      hasNewer: (prepended && overflow > 0) || meta.hasNewer,
      nextBefore:
        !prepended && overflow > 0
          ? (items[0]?.seq ?? meta.nextBefore)
          : meta.nextBefore,
    },
    current.offset + (!prepended ? overflow : 0),
    items.length,
  );
}
