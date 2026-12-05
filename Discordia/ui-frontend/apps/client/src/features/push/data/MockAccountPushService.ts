import {ApiError} from '@discordia/api-client';
import type {
  AccountPushAssociation,
  AccountPushRepository,
  PushDestination,
} from './AccountPushRepository';

function requireActive(signal: AbortSignal) {
  if (signal.aborted) {
    const error = new Error('La sesión de la cuenta cambió');
    error.name = 'AbortError';
    throw error;
  }
}

const LEASE_MS = 15 * 24 * 60 * 60 * 1000;

type Destination = {
  platform: PushDestination['platform'];
  providerIdentity: string;
  accounts: Map<string, AccountPushAssociation>;
};

function providerIdentity({platform, token}: PushDestination): string {
  if (platform === 'android') return token;
  const subscription = JSON.parse(token) as {endpoint?: string};
  if (!subscription.endpoint) throw new ApiError(400, undefined);
  return subscription.endpoint;
}

// La simulación mantiene las asociaciones en memoria durante esta ejecución.
export class MockAccountPushService {
  private readonly destinations = new Map<string, Destination>();
  private version = 0;

  constructor(private readonly now = Date.now) {}

  forAccount(username: string): AccountPushRepository {
    const read = (id: string) =>
      this.destinations.get(id)?.accounts.get(username) ?? null;
    const update = (
      id: string,
      etag: string | undefined,
      changes: Omit<AccountPushAssociation, 'etag'>,
    ) => {
      const destination = this.destinations.get(id);
      if (!destination) throw new ApiError(404, undefined);
      if (read(id)?.etag !== etag) throw new ApiError(412, undefined);
      const association = {...changes, etag: `"${++this.version}"`};
      destination.accounts.set(username, association);
      return association;
    };

    return {
      ensureDestination: async (transport, signal) => {
        requireActive(signal);
        const {id, platform} = transport;
        const identity = providerIdentity(transport);
        for (const [existingId, existing] of this.destinations) {
          if (
            existingId !== id &&
            existing.platform === platform &&
            existing.providerIdentity === identity
          ) {
            throw new ApiError(409, undefined);
          }
        }
        const current = this.destinations.get(id);
        this.destinations.set(id, {
          platform,
          providerIdentity: identity,
          accounts: current?.accounts ?? new Map(),
        });
      },
      read: async (id, signal) => {
        requireActive(signal);
        return read(id);
      },
      renew: async (id, etag, signal) => {
        requireActive(signal);
        return update(id, etag, {
          expiresAt: new Date(this.now() + LEASE_MS).toISOString(),
          paused: read(id)?.paused ?? false,
        });
      },
      setPaused: async (id, etag, paused, signal) => {
        requireActive(signal);
        const current = read(id);
        if (!current) throw new ApiError(404, undefined);
        return update(id, etag, {expiresAt: current.expiresAt, paused});
      },
    };
  }
}
