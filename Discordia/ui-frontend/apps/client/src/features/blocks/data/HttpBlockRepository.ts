import {Endpoints, type ApiClient} from '@discordia/api-client';

import type {BlockedUser, BlockRepository} from '../model/BlockRepository';

type BlockedUsersResponse = {
  items: BlockedUser[];
};

export class HttpBlockRepository implements BlockRepository {
  constructor(private readonly client: ApiClient) {}

  async list(): Promise<BlockedUser[]> {
    const response = await this.client.request<BlockedUsersResponse>(
      Endpoints.users.blocks,
      {auth: true},
    );
    return response.items;
  }

  async block(username: string): Promise<void> {
    await this.client.request<void>(Endpoints.users.block(username), {
      method: 'PUT',
      auth: true,
    });
  }

  async unblock(username: string): Promise<void> {
    await this.client.request<void>(Endpoints.users.block(username), {
      method: 'DELETE',
      auth: true,
    });
  }
}
