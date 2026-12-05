import {Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  mapUserProfileStateToState,
  parseMessageAttachment,
  type AttachmentSendAttempt,
  type AttachmentSendResult,
  type UserProfileResponse,
} from '@discordia/contracts';

import {formatMessageTime} from '../../../shared/format/messageTime';
import {
  colorForUsername,
  initialsFor,
} from '../../../shared/format/userIdentity';
import type {
  ChannelMessageEvent,
  ChatMessage,
  DirectMessageConversation,
  DirectMessageSearchPage,
  MessagePage,
  PublicUserSummary,
} from '../../server/model/ServerModel';
import type {
  ServerMessage,
  MessagingSocket,
} from '../../server/data/MessagingSocket';
import {MessagingSocketError} from '../../server/data/MessagingSocket';
import {
  DirectMessageBlockedError,
  MessageDeleteForbiddenError,
  MessageEditForbiddenError,
} from '../../server/model/ServerErrors';
import type {DirectMessageRepository} from '../model/DirectMessageRepository';

type DmConversationResponse = {
  id: string;
  participantUsername: string;
  lastMessage: ServerMessage | null;
  lastSeq: number;
  lastReadSeq: number;
  hasUnread: boolean;
  unreadCount: number;
};

type DmHistoryResponse = {
  items: ServerMessage[];
  nextBefore: number | null;
  nextAfter: number | null;
};

type DmSearchResponse = {
  items: ServerMessage[];
  total: number;
};

const DM_AROUND_PAGE_SIZE = 20;

function toSummary(
  username: string,
  profile: UserProfileResponse | null,
): PublicUserSummary {
  const name = profile?.alias?.trim() || username;
  return {
    name,
    initials: initialsFor(name),
    color: colorForUsername(username),
    state: profile ? mapUserProfileStateToState(profile.state).state : 'online',
    photo: null,
    username,
    description: profile?.description ?? '',
    createdAt: profile?.metadata.createdAt,
    statusText: profile?.statusText ?? undefined,
  };
}

function toChatMessage(
  message: ServerMessage,
  currentUsername: string | null,
): ChatMessage {
  const attachment = parseMessageAttachment(message.attachment);
  return {
    ...(attachment ? {attachment} : {}),
    id: message.id,
    authorId: message.author,
    authorName: message.author,
    authorInitials: initialsFor(message.author),
    authorColor: colorForUsername(message.author),
    isCurrentUser: message.author === currentUsername,
    text: message.content,
    time: formatMessageTime(message.createdAt),
    timestamp: new Date(message.createdAt).getTime(),
    seq: message.seq,
    conversationId: message.conversationId,
    mentions: message.mentions ?? [],
    ...(message.editedAt
      ? {editedAt: formatMessageTime(message.editedAt)}
      : {}),
  };
}

/**
 * DMs reales: listado e historial por REST, envío y eventos por el WebSocket
 * compartido. Los perfiles de los participantes se resuelven con user-service;
 * messaging solo conoce usernames.
 */
export class HttpDirectMessageRepository implements DirectMessageRepository {
  private readonly profiles = new Map<string, PublicUserSummary>();

  constructor(
    private readonly client: ApiClient,
    private readonly socket: MessagingSocket,
    private readonly currentUsername: string | null,
  ) {}

  async listDirectMessages(): Promise<DirectMessageConversation[]> {
    const response = await this.client.request<{
      items: DmConversationResponse[];
    }>(Endpoints.messaging.conversations, {auth: true});

    return Promise.all(
      response.items.map(async item => {
        const participant = await this.profileFor(item.participantUsername);
        return {
          ...participant,
          id: item.id,
          username: item.participantUsername,
          lastMessagePreview: item.lastMessage?.content,
          unreadCount: item.unreadCount,
          hasUnread: item.hasUnread,
          lastSeq: item.lastSeq,
        };
      }),
    );
  }

  async listDirectMessageHistory(
    conversationId: string,
    before?: number,
  ): Promise<MessagePage> {
    const path = Endpoints.messaging.conversationMessages(conversationId);
    const page = await this.client.request<DmHistoryResponse>(
      before === undefined ? path : `${path}?before=${before}`,
      {auth: true},
    );
    return {
      items: page.items.map(message =>
        toChatMessage(message, this.currentUsername),
      ),
      nextBefore: page.nextBefore,
      nextAfter: page.nextAfter,
    };
  }

  async listDirectMessageHistoryAround(
    conversationId: string,
    seq: number,
  ): Promise<MessagePage> {
    const path = Endpoints.messaging.conversationMessages(conversationId);
    const [older, newer] = await Promise.all([
      this.client.request<DmHistoryResponse>(
        `${path}?before=${seq + 1}&limit=${DM_AROUND_PAGE_SIZE}`,
        {auth: true},
      ),
      this.client.request<DmHistoryResponse>(
        `${path}?after=${seq}&limit=${DM_AROUND_PAGE_SIZE}`,
        {auth: true},
      ),
    ]);
    const byId = new Map<string, ServerMessage>();
    for (const message of [...older.items, ...newer.items]) {
      byId.set(message.id, message);
    }
    const items = [...byId.values()].sort(
      (a, b) => (a.seq ?? 0) - (b.seq ?? 0),
    );
    return {
      items: items.map(message => toChatMessage(message, this.currentUsername)),
      nextBefore: items[0]?.seq ?? null,
      nextAfter: items[items.length - 1]?.seq ?? null,
    };
  }

  async searchDirectMessages(
    conversationId: string,
    query: string,
    author?: string,
    limit?: number,
    offset?: number,
  ): Promise<DirectMessageSearchPage> {
    const params = [
      `q=${encodeURIComponent(query)}`,
      ...(author ? [`author=${encodeURIComponent(author)}`] : []),
      ...(limit !== undefined ? [`limit=${limit}`] : []),
      ...(offset !== undefined ? [`offset=${offset}`] : []),
    ];
    const path = `${Endpoints.messaging.conversationSearch(
      conversationId,
    )}?${params.join('&')}`;
    const page = await this.client.request<DmSearchResponse>(path, {
      auth: true,
    });
    return {
      total: page.total,
      items: page.items.map(message => {
        const mapped = toChatMessage(message, this.currentUsername);
        return {
          ...mapped,
          conversationId: message.conversationId ?? conversationId,
        };
      }),
    };
  }

  async sendDirectMessage(
    recipientUsername: string,
    text: string,
  ): Promise<ChatMessage> {
    this.requireOtherRecipient(recipientUsername);
    try {
      const message = await this.socket.sendDirectMessage(
        recipientUsername,
        text,
      );
      return this.confirmSentMessage(message);
    } catch (error) {
      if (error instanceof MessagingSocketError && error.code === 'blocked') {
        throw new DirectMessageBlockedError();
      }
      throw error;
    }
  }

  async sendDirectMessageWithAttachment(
    recipientUsername: string,
    text: string,
    attempt: AttachmentSendAttempt,
  ): Promise<AttachmentSendResult<ChatMessage>> {
    this.requireOtherRecipient(recipientUsername);
    try {
      const {message, reservation} = await this.socket.sendAttachment(
        {recipientUsername},
        text,
        attempt,
      );
      return {message: this.confirmSentMessage(message), reservation};
    } catch (error) {
      if (error instanceof MessagingSocketError && error.code === 'blocked') {
        throw new DirectMessageBlockedError();
      }
      throw error;
    }
  }

  private requireOtherRecipient(recipientUsername: string): void {
    if (
      this.currentUsername &&
      recipientUsername.trim().toLowerCase() ===
        this.currentUsername.trim().toLowerCase()
    ) {
      throw new Error('No podés enviarte un mensaje directo a vos mismo');
    }
  }

  private confirmSentMessage(message: ServerMessage): ChatMessage {
    return toChatMessage(
      {...message, author: message.author || this.currentUsername || ''},
      this.currentUsername,
    );
  }

  async editDirectMessage(messageId: string, text: string): Promise<void> {
    try {
      await this.socket.editDirectMessage(messageId, text);
    } catch (error) {
      if (error instanceof MessagingSocketError && error.code === 'forbidden') {
        throw new MessageEditForbiddenError();
      }
      throw error;
    }
  }

  async deleteDirectMessage(messageId: string): Promise<void> {
    try {
      await this.socket.deleteDirectMessage(messageId);
    } catch (error) {
      if (error instanceof MessagingSocketError && error.code === 'forbidden') {
        throw new MessageDeleteForbiddenError();
      }
      throw error;
    }
  }

  subscribeToDirectMessages(
    conversationId: string,
    onEvent: (event: ChannelMessageEvent) => void,
  ): () => void {
    return this.socket.onDirectMessage(event => {
      if (event.type === 'deleted') {
        if (event.conversationId === conversationId) {
          onEvent({type: 'deleted', messageId: event.messageId});
        }
        return;
      }
      if (event.message.conversationId !== conversationId) {
        return;
      }
      onEvent({
        type: event.type,
        message: toChatMessage(event.message, this.currentUsername),
      });
    });
  }

  subscribeToAllDirectMessages(
    onMessage: (conversationId: string) => void,
  ): () => void {
    return this.socket.onDirectMessage(event => {
      const conversationId =
        event.type === 'deleted'
          ? event.conversationId
          : event.message.conversationId;
      if (conversationId) {
        onMessage(conversationId);
      }
    });
  }

  subscribeToIncomingDirectMessages(
    onMessage: (conversationId: string) => void,
  ): () => void {
    const me = this.currentUsername?.toLowerCase() ?? null;
    return this.socket.onDirectMessage(event => {
      if (event.type !== 'created') return;
      const {author, conversationId} = event.message;
      if (!conversationId || author.toLowerCase() === me) return;
      onMessage(conversationId);
    });
  }

  subscribeToReconnect(onReconnect: () => void): () => void {
    return this.socket.onReconnect(onReconnect);
  }

  async markDirectMessageRead(
    conversationId: string,
    lastReadSeq: number,
  ): Promise<void> {
    await this.client.request<void>(
      Endpoints.messaging.conversationReadState(conversationId),
      {
        method: 'PUT',
        body: {lastReadSeq},
        auth: true,
      },
    );
  }

  private async profileFor(username: string): Promise<PublicUserSummary> {
    const cached = this.profiles.get(username);
    if (cached) {
      return cached;
    }
    try {
      const response = await this.client.request<UserProfileResponse>(
        Endpoints.users.profile(username.toLowerCase()),
        {auth: true},
      );
      const summary = toSummary(username, response);
      this.profiles.set(username, summary);
      return summary;
    } catch {
      const summary = toSummary(username, null);
      this.profiles.set(username, summary);
      return summary;
    }
  }
}
