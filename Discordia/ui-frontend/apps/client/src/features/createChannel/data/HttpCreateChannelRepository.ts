import type {ApiClient} from '@discordia/api-client';
import type {ChannelType, CreateChannelRequest} from '@discordia/contracts';
import {Endpoints} from '@discordia/api-client';

import type {CreateChannelRepository} from '../model/CreateChannelRepository';

export class HttpCreateChannelRepository implements CreateChannelRepository {
  constructor(private readonly client: ApiClient) {}

  async createChannel(
    serverId: string,
    name: string,
    type: ChannelType,
    categoryId?: string,
  ): Promise<void> {
    const body: CreateChannelRequest = {serverId, name, type, categoryId};
    await this.client.request(Endpoints.servers.createChannel, {
      method: 'POST',
      body,
      auth: true,
    });
  }
}
