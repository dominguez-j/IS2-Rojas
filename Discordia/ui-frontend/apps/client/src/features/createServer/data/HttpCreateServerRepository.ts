import type {ApiClient} from '@discordia/api-client';
import {Endpoints} from '@discordia/api-client';

import type {CreateServerRepository} from '../model/CreateServerRepository';

type CreatedServerResponse = {serverId: string};

export class HttpCreateServerRepository implements CreateServerRepository {
  constructor(private readonly client: ApiClient) {}

  async createServer(name: string, description?: string): Promise<string> {
    const created = await this.client.request<CreatedServerResponse>(
      Endpoints.servers.create,
      {
        method: 'POST',
        body: {name, description},
        auth: true,
      },
    );
    return created.serverId;
  }
}
