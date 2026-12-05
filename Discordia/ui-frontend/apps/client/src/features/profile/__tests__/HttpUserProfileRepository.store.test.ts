import {effect} from '@preact/signals-react';
import {ApiClient} from '@discordia/api-client';
import type {CompactProfile, UserProfileResponse} from '@discordia/contracts';

import {HttpUserProfileRepository} from '../data/HttpUserProfileRepository';
import type {ProfileCacheAccess} from '../../../shared/cache/UserProfileCache';

const profileResponse: UserProfileResponse = {
  profileId: 'profile-1',
  username: 'novauser',
  alias: 'Nova',
  description: 'Hola, soy Nova',
  state: 'ONLINE',
  statusText: 'Jugando ajedrez',
  metadata: {
    createdAt: '2024-01-01T00:00:00.000Z',
    updatedAt: '2024-01-02T00:00:00.000Z',
    deletedAt: null,
  },
  email: 'nova@ejemplo.com',
};

const cachedProfile: CompactProfile = {
  username: 'novauser',
  alias: 'Alias guardado',
  description: 'Bio guardada',
  state: 'idle',
  fallbackColor: '#AB12EF',
  photo: 'blob:local-avatar',
};

function setup(cache: ProfileCacheAccess, fetchFn: jest.Mock) {
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  return new HttpUserProfileRepository(client, 'NovaUser', cache);
}

function cacheWith(profile: CompactProfile | null): ProfileCacheAccess {
  return {
    get: jest.fn().mockResolvedValue(profile),
    saveProfile: jest.fn().mockResolvedValue(undefined),
    saveAvatar: jest.fn().mockResolvedValue(null),
    removeAvatar: jest.fn().mockResolvedValue(undefined),
  };
}

function responseBody(body: unknown, status = 200) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  };
}

describe('HttpUserProfileRepository reactivo', () => {
  it('publica primero la caché y espera al remoto antes de resolver refreshProfile', async () => {
    let releaseRemote!: () => void;
    const remoteGate = new Promise<void>(resolve => {
      releaseRemote = resolve;
    });
    const fetchFn = jest.fn().mockImplementation(async (url: string) => {
      if (url.endsWith('/avatar')) return responseBody(null, 503);
      await remoteGate;
      return responseBody(profileResponse);
    });
    const repository = setup(cacheWith(cachedProfile), fetchFn);
    const sources: string[] = [];
    const dispose = effect(() => {
      const snapshot = repository.profileStore.value.value;
      if (snapshot) sources.push(snapshot.source);
    });

    try {
      let settled = false;
      const pending = repository.refreshProfile().then(outcome => {
        settled = true;
        return outcome;
      });

      await Promise.resolve();
      await Promise.resolve();
      await Promise.resolve();

      expect(repository.profileStore.value.value).toMatchObject({
        source: 'cache',
        profile: {alias: 'Alias guardado'},
      });
      expect(settled).toBe(false);

      releaseRemote();
      const outcome = await pending;

      expect(outcome.status).toBe('success');
      expect(sources).toEqual(['cache', 'remote']);
      expect(repository.profileStore.value.value).toMatchObject({
        source: 'remote',
        profile: {alias: 'Nova', photo: 'blob:local-avatar'},
      });
      expect(repository.profileStore.isLoading.value).toBe(false);
    } finally {
      dispose();
    }
  });

  it('conserva la caché publicada y devuelve error si falla el remoto', async () => {
    const fetchFn = jest
      .fn()
      .mockImplementation((url: string) =>
        Promise.resolve(
          url.endsWith('/avatar')
            ? responseBody(null, 503)
            : responseBody({error: 'boom'}, 500),
        ),
      );
    const repository = setup(cacheWith(cachedProfile), fetchFn);

    const outcome = await repository.refreshProfile();

    expect(outcome.status).toBe('error');
    expect(repository.profileStore.value.value).toMatchObject({
      source: 'cache',
      profile: {alias: 'Alias guardado'},
    });
    expect(repository.profileStore.error.value).toBeTruthy();
    expect(repository.profileStore.isLoading.value).toBe(false);
  });
});
