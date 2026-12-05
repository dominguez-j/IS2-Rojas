import type {ApiClient} from '@discordia/api-client';
import type {CreateCategoryRequest} from '@discordia/contracts';
import {Endpoints} from '@discordia/api-client';

import type {CreateCategoryRepository} from '../model/CreateCategoryRepository';

/**
 * Creación de categorías contra el gateway (`POST /servers/categories`).
 */
export class HttpCreateCategoryRepository implements CreateCategoryRepository {
  constructor(private readonly client: ApiClient) {}

  async createCategory(serverId: string, name: string): Promise<void> {
    const body: CreateCategoryRequest = {serverId, name};
    await this.client.request(Endpoints.servers.createCategory, {
      method: 'POST',
      body,
      auth: true,
    });
  }
}
