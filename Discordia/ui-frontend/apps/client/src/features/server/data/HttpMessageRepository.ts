import {
  createMessageWindow,
  emptyMessageMeta,
  type MessageWindow,
} from '../model/MessageWindow';
import type {
  ChannelMessagesCacheAccess,
  MessageCacheChange,
  CachedMessagePage,
} from '../../../shared/cache/ChannelMessagesCache';
import {
  CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE,
  CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE,
  CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
} from '../../../shared/cache/channelMessageLimits';
import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  parseMessageAttachment,
  type AttachmentSendAttempt,
  type AttachmentSendResult,
} from '@discordia/contracts';

import {formatMessageTime} from '../../../shared/format/messageTime';
import type {
  ChannelMessageEvent,
  ChatMessage,
  MessagePage,
  MessageSearchPage,
} from '../model/ServerModel';
import {
  MessageBlockedError,
  MessageHistoryUnavailableError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../model/ServerErrors';
import type {
  PendingMessageRepository,
  ServerMessageRepository,
} from '../model/ServerRepository';
import {serverColor, serverInitials} from './HttpServerRepository';
import {
  MessagingSocketError,
  type MessagingSocket,
  type ServerMessage,
} from './MessagingSocket';

/** Respuesta de `GET /api/v1/channels/{id}/messages` (messaging-service). */
export type MessageHistoryResponse = {
  items: ServerMessage[];
  nextBefore: number | null;
  nextAfter: number | null;
  nextChangeSeq?: number | null;
};

/** Respuesta de `GET /api/v1/channels/search` (messaging-service). */
export type MessageSearchResponse = {
  items: ServerMessage[];
  total: number;
};

const AROUND_PAGE_SIZE = 20;

/**
 * El backend solo conoce el username del autor: el nombre visible, iniciales y
 * color se derivan de ahí. El perfil propio lo completa el ViewModel con
 * `MessageAuthor` cuando el mensaje es del usuario actual.
 */
export function toChatMessage(
  message: ServerMessage,
  currentUsername: string | null,
): ChatMessage {
  const attachment = parseMessageAttachment(message.attachment);
  return {
    ...(attachment ? {attachment} : {}),
    id: message.id,
    sentAt: message.createdAt,
    editedAtISO: message.editedAt,
    authorId: message.author,
    authorName: message.author,
    authorInitials: serverInitials(message.author),
    authorColor: serverColor(message.author),
    isCurrentUser: message.author === currentUsername,
    text: message.content,
    time: formatMessageTime(message.createdAt),
    timestamp: new Date(message.createdAt).getTime(),
    seq: message.seq,
    mentions: message.mentions ?? [],
    reactions: (message.reactions ?? []).map(reaction => ({
      emoji: reaction.emoji,
      count: reaction.usernames.length,
      reactedByMe:
        currentUsername !== null &&
        reaction.usernames.includes(currentUsername),
    })),
    ...(message.editedAt
      ? {editedAt: formatMessageTime(message.editedAt)}
      : {}),
  };
}

/**
 * Mensajes de canal reales: historial por REST y envío, edición, eliminación y
 * eventos por WebSocket. Los MD viven en `HttpDirectMessageRepository`.
 */
export class HttpMessageRepository implements ServerMessageRepository {
  private readonly windows = new Map<string, MessageWindow>();
  private readonly lastSeqByChannel = new Map<string, number>();
  private readonly lastChangeSeqByChannel = new Map<string, number>();

  constructor(
    private readonly client: ApiClient,
    private readonly socket: MessagingSocket,
    private readonly pending: PendingMessageRepository,
    private readonly currentUsername: string | null,
    private readonly cache?: ChannelMessagesCacheAccess | null,
  ) {}

  associateServer(serverId: string, channelIds: string[]): void {
    this.cache?.associateServer?.(serverId, channelIds);
  }

  messageWindow(channelId: string): MessageWindow {
    const create = () => {
      const cached = this.cache?.peek(channelId);
      const items =
        cached?.items
          .slice(-CHANNEL_MESSAGES_MAX_CONTENT_SIZE)
          .map(message => toChatMessage(message, this.currentUsername)) ?? [];
      const window = createMessageWindow(
        cached
          ? {
              items,
              offset: 0,
              total: items.length,
              meta: {
                ...emptyMessageMeta(),
                nextBefore: cached.nextBefore,
                nextAfter: cached.nextAfter,
                latestKnownSeq: items.at(-1)?.seq ?? 0,
              },
            }
          : undefined,
      );
      this.cache?.bindView?.(channelId, {
        skipHydrate: true,
        read: () => {
          const snapshot = window.value;
          if (!snapshot.meta) return null;
          const items = snapshot.items.flatMap(message => {
            if (message.pending || message.seq === undefined || !message.sentAt)
              return [];
            return [
              {
                id: message.id,
                seq: message.seq,
                author: message.authorId,
                content: message.text,
                createdAt: message.sentAt,
                editedAt: message.editedAtISO ?? null,
                mentions: message.mentions,
              },
            ];
          });
          return {
            items,
            nextBefore: snapshot.meta.nextBefore,
            nextAfter: snapshot.meta.nextAfter,
          };
        },
        apply: (page, change) => this.applyCache(window, page, change),
        clear: () => window.clear(),
      });
      return window;
    };
    if (this.cache?.sharedView) return this.cache.sharedView(channelId, create);
    let window = this.windows.get(channelId);
    if (!window) {
      window = create();
      this.windows.set(channelId, window);
    }
    return window;
  }

  private applyCache(
    window: MessageWindow,
    page: CachedMessagePage,
    change: MessageCacheChange,
  ): void {
    const current = window.value;
    const meta = current.meta ?? emptyMessageMeta();
    if (['read', 'replace', 'older'].includes(change.kind)) {
      if (
        window.active ||
        (current.items.length > 0 && change.kind !== 'replace')
      )
        return;
      const items = page.items
        .slice(-CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE)
        .map(message => toChatMessage(message, this.currentUsername));
      window.publish(
        items,
        {
          ...meta,
          nextBefore:
            page.items.length > items.length
              ? (items[0]?.seq ?? page.nextBefore)
              : page.nextBefore,
          nextAfter: items.at(-1)?.seq ?? null,
          latestKnownSeq: page.items.at(-1)?.seq ?? 0,
          hasNewer: false,
        },
        0,
        items.length,
      );
      return;
    }
    const message = page.items.find(item => item.id === change.id);
    const found = current.items.some(item => item.id === change.id);
    // Mientras se mira un tramo viejo, un alta fuera de la ventana no se
    // publica: la fila no corresponde y el aviso de mensajes nuevos ya está.
    if (change.kind === 'upsert' && message && !found && meta.hasNewer) return;
    let items = current.items;
    if (change.kind === 'delete')
      items = items.filter(item => item.id !== change.id);
    else if (message) {
      const mapped = toChatMessage(message, this.currentUsername);
      if (found)
        items = items.map(item => (item.id === mapped.id ? mapped : item));
      else if (change.kind === 'upsert' && !meta.hasNewer)
        items = [...items, mapped];
    }
    items = [...items].sort((a, b) =>
      a.pending ? 1 : b.pending ? -1 : (a.seq ?? 0) - (b.seq ?? 0),
    );
    const dropped = Math.max(
      0,
      items.length - CHANNEL_MESSAGES_MAX_CONTENT_SIZE,
    );
    items = items.slice(-CHANNEL_MESSAGES_MAX_CONTENT_SIZE);
    window.publish(
      items,
      {
        ...meta,
        latestKnownSeq: Math.max(meta.latestKnownSeq, message?.seq ?? 0),
        nextAfter: items.at(-1)?.seq ?? meta.nextAfter,
        nextBefore:
          dropped > 0 ? (items[0]?.seq ?? meta.nextBefore) : meta.nextBefore,
      },
      current.offset + dropped,
      items.length,
    );
  }

  peekMessages(channelId: string): MessagePage | null {
    const current = this.messageWindow(channelId).value;
    return current.meta
      ? {
          items: current.items,
          nextBefore: current.meta.nextBefore,
          nextAfter: current.meta.nextAfter,
        }
      : null;
  }

  async getCachedMessages(
    channelId: string,
    before?: number,
    direction: 'older' | 'newer' = 'older',
  ): Promise<MessagePage | null> {
    const page = await this.cache?.get(channelId).catch(() => null);
    if (!page) return null;
    const items =
      before === undefined
        ? page.items.slice(-CHANNEL_MESSAGES_MAX_CONTENT_STARTING_SIZE)
        : direction === 'older'
          ? page.items
              .filter(message => message.seq < before)
              .slice(-CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE)
          : page.items
              .filter(message => message.seq > before)
              .slice(0, CHANNEL_MESSAGES_WINDOW_BATCH_SLIDE);
    if (
      before !== undefined &&
      (items.length === 0 ||
        (direction === 'newer' && before < (page.items[0]?.seq ?? 0)))
    )
      return null;
    return {
      items: items.map(message => toChatMessage(message, this.currentUsername)),
      nextBefore:
        items.length > 0 && (page.items[0]?.seq ?? 0) < (items[0]?.seq ?? 0)
          ? items[0]!.seq
          : page.nextBefore,
      nextAfter: page.nextAfter,
    };
  }

  async listMessages(
    channelId: string,
    before?: number,
    options?: {direction?: 'older' | 'newer'; limit?: number},
  ): Promise<MessagePage> {
    const path = Endpoints.messaging.channelMessages(channelId);
    let page: MessageHistoryResponse;
    try {
      const query: string[] = [];
      if (before !== undefined)
        query.push(
          (options?.direction === 'newer' ? 'after=' : 'before=') + before,
        );
      if (options?.limit !== undefined) query.push('limit=' + options.limit);
      page = await this.client.request<MessageHistoryResponse>(
        query.length > 0 ? path + '?' + query.join('&') : path,
        {auth: true},
      );
    } catch (error) {
      if (
        error instanceof ApiError &&
        (error.status === 403 || error.status === 404)
      ) {
        await this.cache?.remove(channelId).catch(() => undefined);
        throw new MessageHistoryUnavailableError();
      }
      throw error;
    }
    if (before === undefined)
      await this.cache?.replace(channelId, page).catch(() => undefined);
    else await this.cache?.mergeOlder(channelId, page).catch(() => undefined);

    // Solo la página inicial siembra los cursores de la suscripción: las páginas
    // viejas no deben mover `afterSeq` ni `afterChangeSeq` hacia atrás.
    if (before === undefined) {
      if (page.nextAfter !== null)
        this.lastSeqByChannel.set(channelId, page.nextAfter);
      else this.lastSeqByChannel.delete(channelId);
      if (typeof page.nextChangeSeq === 'number') {
        this.lastChangeSeqByChannel.set(channelId, page.nextChangeSeq);
      } else {
        this.lastChangeSeqByChannel.delete(channelId);
      }
    }

    return {
      items: page.items.map(message =>
        toChatMessage(message, this.currentUsername),
      ),
      nextBefore: page.nextBefore,
      nextAfter: page.nextAfter,
      nextChangeSeq: page.nextChangeSeq ?? null,
    };
  }

  async searchMessages(
    serverId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ): Promise<MessageSearchPage> {
    const page = await this.client.request<MessageSearchResponse>(
      Endpoints.messaging.searchMessages(
        serverId,
        query,
        author,
        limit,
        offset,
      ),
      {auth: true},
    );

    return {
      total: page.total,
      items: page.items.flatMap(message =>
        message.channelId
          ? [
              {
                ...toChatMessage(message, this.currentUsername),
                channelId: message.channelId,
              },
            ]
          : [],
      ),
    };
  }

  async listMessagesAround(
    channelId: string,
    seq: number,
  ): Promise<MessagePage> {
    const path = Endpoints.messaging.channelMessages(channelId);
    const [older, newer] = await Promise.all([
      this.client.request<MessageHistoryResponse>(
        `${path}?before=${seq + 1}&limit=${AROUND_PAGE_SIZE}`,
        {auth: true},
      ),
      this.client.request<MessageHistoryResponse>(
        `${path}?after=${seq}&limit=${AROUND_PAGE_SIZE}`,
        {auth: true},
      ),
    ]);

    const byId = new Map<string, ServerMessage>();
    for (const message of [...older.items, ...newer.items]) {
      byId.set(message.id, message);
    }
    const items = [...byId.values()].sort((a, b) => a.seq - b.seq);
    const maxSeq = items[items.length - 1]?.seq;
    const maxChangeSeq = items.reduce(
      (current, message) => Math.max(current, message.changeSeq ?? 0),
      0,
    );
    if (maxSeq !== undefined) {
      this.advanceCursor(this.lastSeqByChannel, channelId, maxSeq);
    }
    if (maxChangeSeq > 0) {
      this.advanceCursor(this.lastChangeSeqByChannel, channelId, maxChangeSeq);
    }

    return {
      items: items.map(message => toChatMessage(message, this.currentUsername)),
      nextBefore: items[0]?.seq ?? null,
      nextAfter: maxSeq ?? null,
      nextChangeSeq: maxChangeSeq || null,
      hasNewer: newer.items.length >= AROUND_PAGE_SIZE,
    };
  }

  async listMessagesAfter(
    channelId: string,
    afterSeq: number,
  ): Promise<MessagePage> {
    const path = `${Endpoints.messaging.channelMessages(
      channelId,
    )}?after=${afterSeq}&limit=${AROUND_PAGE_SIZE}`;
    const page = await this.client.request<MessageHistoryResponse>(path, {
      auth: true,
    });
    const maxSeq = page.items[page.items.length - 1]?.seq;
    const maxChangeSeq = page.items.reduce(
      (current, message) => Math.max(current, message.changeSeq ?? 0),
      0,
    );
    if (maxSeq !== undefined) {
      this.advanceCursor(this.lastSeqByChannel, channelId, maxSeq);
    }
    if (maxChangeSeq > 0) {
      this.advanceCursor(this.lastChangeSeqByChannel, channelId, maxChangeSeq);
    }
    return {
      items: page.items.map(message =>
        toChatMessage(message, this.currentUsername),
      ),
      nextBefore: page.nextBefore,
      nextAfter: page.nextAfter,
      nextChangeSeq: page.nextChangeSeq ?? (maxChangeSeq || null),
      hasNewer: page.items.length >= AROUND_PAGE_SIZE,
    };
  }

  async sendMessage(channelId: string, text: string): Promise<ChatMessage> {
    try {
      const message = await this.socket.sendMessage(channelId, text);
      return await this.confirmSentMessage(channelId, message);
    } catch (error) {
      throw this.toMessageSendError(error);
    }
  }

  async sendMessageWithAttachment(
    channelId: string,
    text: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ChatMessage>> {
    try {
      const {message, reservation} = await this.socket.sendAttachment(
        {channelId},
        text,
        attempt,
      );
      return {
        message: await this.confirmSentMessage(channelId, message),
        reservation,
      };
    } catch (error) {
      throw this.toMessageSendError(error);
    }
  }

  private async confirmSentMessage(
    channelId: string,
    message: ServerMessage,
  ): Promise<ChatMessage> {
    const confirmed = {
      ...message,
      author: message.author || this.currentUsername || '',
    };
    await this.cache?.upsert(channelId, confirmed).catch(() => undefined);
    return toChatMessage(confirmed, this.currentUsername);
  }

  private toMessageSendError(error: unknown): unknown {
    return error instanceof MessagingSocketError &&
      error.code === 'blocked_word'
      ? new MessageBlockedError()
      : error;
  }

  subscribeToMessages(
    channelId: string,
    onEvent: (event: ChannelMessageEvent) => void,
  ): () => void {
    return this.socket.subscribe(
      channelId,
      event => {
        if (event.type === 'created' || event.type === 'updated') {
          void this.cache
            ?.upsert(channelId, event.message)
            .catch(() => undefined);
          onEvent({
            type: event.type,
            message: toChatMessage(event.message, this.currentUsername),
          });
        } else if (event.type === 'deleted') {
          void this.cache
            ?.deleteMessage(channelId, event.messageId, event.seq)
            .catch(() => undefined);
          onEvent({type: 'deleted', messageId: event.messageId});
        } else if (event.type === 'reaction') {
          onEvent({
            type: 'reaction',
            messageId: event.messageId,
            reaction: {
              emoji: event.reaction.emoji,
              count: event.reaction.usernames.length,
              reactedByMe:
                this.currentUsername !== null &&
                event.reaction.usernames.includes(this.currentUsername),
            },
          });
        } else {
          onEvent({type: 'resync'});
        }
      },
      this.lastSeqByChannel.get(channelId),
      this.lastChangeSeqByChannel.get(channelId),
    );
  }

  private advanceCursor(
    cursors: Map<string, number>,
    channelId: string,
    value: number,
  ): void {
    const previous = cursors.get(channelId);
    if (previous === undefined || value > previous) {
      cursors.set(channelId, value);
    }
  }

  async editMessage(
    channelId: string,
    messageId: string,
    text: string,
  ): Promise<void> {
    try {
      await this.socket.editMessage(messageId, text);
      await this.cache?.edit(channelId, messageId, text).catch(() => undefined);
    } catch (error) {
      if (error instanceof MessagingSocketError && error.code === 'forbidden') {
        throw new MessageEditForbiddenError();
      }
      throw error;
    }
  }

  async deleteMessage(channelId: string, messageId: string): Promise<void> {
    try {
      await this.socket.deleteMessage(messageId);
      await this.cache
        ?.deleteMessage(channelId, messageId)
        .catch(() => undefined);
    } catch (error) {
      // El servidor deniega el borrado de mensajes ajenos sin `manage_messages`:
      // es un caso esperado de la moderación, no un fallo de transporte.
      if (error instanceof MessagingSocketError && error.code === 'forbidden') {
        throw new MessageDeleteForbiddenError();
      }
      throw error;
    }
  }

  async toggleReaction(
    _channelId: string,
    messageId: string,
    emoji: string,
  ): Promise<void> {
    await this.socket.toggleReaction(messageId, emoji);
  }

  listDirectMessages() {
    return this.pending.listDirectMessages();
  }
}
