import {Endpoints, type ApiClient} from '@discordia/api-client';
import type {AvatarThumbnailResponse} from '@discordia/contracts';

export class HttpAvatarThumbnailRepository {
  constructor(private readonly client: Pick<ApiClient, 'request'>) {}

  get(username: string): Promise<AvatarThumbnailResponse> {
    return this.client.request<AvatarThumbnailResponse>(
      Endpoints.users.avatarThumbnail(username),
      {auth: true},
    );
  }

  async download(url: string, signal?: AbortSignal): Promise<Blob> {
    const response = await (signal ? fetch(url, {signal}) : fetch(url));
    if (!response.ok) {
      throw new Error(
        `Error al descargar la miniatura (HTTP ${response.status}).`,
      );
    }
    return response.blob();
  }
}
