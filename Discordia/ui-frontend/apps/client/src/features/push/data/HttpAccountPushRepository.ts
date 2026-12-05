import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';
import type {
  AccountPushAssociation,
  AccountPushRepository,
  PushDestination,
} from './AccountPushRepository';

function etag(response: Response): string {
  const version = response.headers.get('ETag');
  if (!version) throw new Error('NS no devolvió la versión del registro push');
  return version;
}

async function association(
  response: Response,
): Promise<AccountPushAssociation> {
  const version = etag(response);
  const {expiresAt, paused} = await response.json();
  if (
    typeof expiresAt !== 'string' ||
    !Number.isFinite(Date.parse(expiresAt)) ||
    typeof paused !== 'boolean'
  ) {
    throw new Error('NS devolvió una asociación push inválida');
  }
  return {expiresAt, paused, etag: version};
}

export class HttpAccountPushRepository implements AccountPushRepository {
  constructor(private readonly api: ApiClient) {}

  async ensureDestination(
    destination: PushDestination,
    signal: AbortSignal,
  ): Promise<void> {
    const path = Endpoints.notifications.destination(destination.id);
    let generation: string | undefined;
    try {
      generation = etag(await this.api.requestResponse(path, {signal}));
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 404) throw error;
    }
    await this.api.requestResponse(path, {
      method: 'PUT',
      headers: generation ? {'If-Match': generation} : undefined,
      body: {
        platform: destination.platform,
        provider: destination.platform === 'web' ? 'webpush' : 'expo',
        token: destination.token,
      },
      signal,
    });
  }

  async read(
    id: string,
    signal: AbortSignal,
  ): Promise<AccountPushAssociation | null> {
    try {
      return await association(
        await this.api.requestResponse(
          Endpoints.notifications.association(id),
          {signal},
        ),
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 404) return null;
      throw error;
    }
  }

  async renew(
    id: string,
    version: string | undefined,
    signal: AbortSignal,
  ): Promise<AccountPushAssociation> {
    return association(
      await this.api.requestResponse(Endpoints.notifications.association(id), {
        method: 'PUT',
        headers: version ? {'If-Match': version} : undefined,
        signal,
      }),
    );
  }

  async setPaused(
    id: string,
    version: string,
    paused: boolean,
    signal: AbortSignal,
  ): Promise<AccountPushAssociation> {
    await this.api.requestResponse(Endpoints.notifications.association(id), {
      method: 'PATCH',
      headers: {'If-Match': version},
      body: {paused},
      signal,
    });
    const current = await this.read(id, signal);
    if (!current)
      throw new Error('La asociación push dejó de estar disponible');
    return current;
  }
}
