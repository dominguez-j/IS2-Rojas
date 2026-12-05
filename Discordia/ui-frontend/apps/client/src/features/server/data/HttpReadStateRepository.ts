import {Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';

import type {
  ChannelActivity,
  ChannelMention,
  ChannelReadState,
  ReadStateRepository,
} from '../model/ReadStateRepository';
import type {MessagingSocket} from './MessagingSocket';

/** Respuesta de `GET /api/v1/channels/read-states` (messaging-service). */
export type ReadStateListResponse = {
  items: {
    channelId: string;
    serverId: string;
    lastSeq: number;
    lastReadSeq: number;
    hasUnread: boolean;
    hasMention?: boolean;
    mentionCount?: number;
  }[];
};

/**
 * messaging-service acota `lastReadSeq` al último mensaje del canal, así que
 * el máximo representable significa "leí todo lo que hay": el chat no
 * necesita conocer los `seq` de sus mensajes.
 */
const READ_EVERYTHING = Number.MAX_SAFE_INTEGER;

export class HttpReadStateRepository implements ReadStateRepository {
  constructor(
    private readonly client: ApiClient,
    private readonly socket: MessagingSocket,
  ) {}

  async listReadStates(): Promise<ChannelReadState[]> {
    const response = await this.client.request<ReadStateListResponse>(
      Endpoints.messaging.readStates,
      {auth: true},
    );
    return response.items.map(
      ({channelId, serverId, hasUnread, hasMention, mentionCount}) => ({
        channelId,
        serverId,
        hasUnread,
        hasMention: hasMention ?? false,
        mentionCount: mentionCount ?? (hasMention ? 1 : 0),
      }),
    );
  }

  async markChannelRead(channelId: string): Promise<void> {
    await this.client.request<void>(
      Endpoints.messaging.channelReadState(channelId),
      {
        method: 'PUT',
        auth: true,
        body: {lastReadSeq: READ_EVERYTHING},
      },
    );
  }

  async markServerRead(serverId: string): Promise<void> {
    await this.client.request<void>(
      Endpoints.messaging.serverReadStates(serverId),
      {
        method: 'PUT',
        auth: true,
      },
    );
  }

  subscribeToActivity(
    onActivity: (activity: ChannelActivity) => void,
  ): () => void {
    return this.socket.onActivity(({channelId, serverId}) =>
      onActivity({channelId, serverId}),
    );
  }

  subscribeToMentions(
    onMention: (mention: ChannelMention) => void,
  ): () => void {
    return this.socket.onMention(({channelId, serverId, message}) =>
      onMention({channelId, serverId, messageId: message.id}),
    );
  }

  refreshWatchedChannels(): void {
    this.socket.refreshWatchedChannels();
  }
}
