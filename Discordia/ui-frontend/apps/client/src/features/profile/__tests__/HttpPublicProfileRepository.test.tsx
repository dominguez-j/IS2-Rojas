import {Text} from 'react-native';
import {act, render, screen} from '@testing-library/react-native';
import type {ApiClient} from '@discordia/api-client';
import type {
  AvatarCrop,
  AvatarThumbnailResponse,
  UserProfileResponse,
} from '@discordia/contracts';

import {PublicProfileCache} from '../../../shared/cache/PublicProfileCache';
import type {
  PublicProfileSnapshot,
  PublicProfileStorage,
  StoredThumbnail,
} from '../../../shared/cache/PublicProfileCacheStore';
import {HttpPublicProfileRepository} from '../data/HttpPublicProfileRepository';

import {
  ProfileProvider,
  usePublicThumbnail,
} from '../../../shared/profile/ProfileProvider';
import {RealtimeProvider} from '../../../shared/realtime/RealtimeProvider';
import {FrameHandlerRegistry} from '../../../shared/realtime/application/FrameHandlerRegistry';
import {RealtimeCommandExecutor} from '../../../shared/realtime/application/RealtimeCommandExecutor';
import {RealtimeCommandFactory} from '../../../shared/realtime/application/RealtimeCommandFactory';
import {RealtimeCommandPipeline} from '../../../shared/realtime/application/RealtimeCommandPipeline';
import {ReactiveMessagingSocket} from '../../../shared/realtime/data/ReactiveMessagingSocket';
import {systemRealtimeScheduler} from '../../../shared/realtime/data/systemRealtimeScheduler';
import type {RealtimeEventSource} from '../../../shared/realtime/model/RealtimeEventSource';
import type {WebSocketLike} from '../../server/data/MessagingSocket';
import {
  thumbnailReconcileRegistration,
  thumbnailRefreshRegistration,
  type ThumbnailRefreshContext,
} from '../model/ThumbnailRefreshCommand';

class MemoryPublicProfileStorage implements PublicProfileStorage {
  constructor(
    private readonly uriFor = (username: string, _uploadId: string) =>
      `memory:${username}`,
  ) {}

  profiles = new Map<string, PublicProfileSnapshot>();
  thumbnails = new Map<string, {blob: Blob; uploadId: string}>();

  async getProfile(username: string) {
    return this.profiles.get(username) ?? null;
  }

  async listProfiles() {
    return [...this.profiles.values()];
  }

  async putProfile(snapshot: PublicProfileSnapshot) {
    this.profiles.set(snapshot.username, snapshot);
  }

  async deleteProfile(username: string) {
    this.profiles.delete(username);
  }

  async getThumbnail(username: string): Promise<StoredThumbnail | null> {
    const thumbnail = this.thumbnails.get(username);
    return thumbnail
      ? {
          uri: this.uriFor(username, thumbnail.uploadId),
          bytes: thumbnail.blob.size,
          uploadId: thumbnail.uploadId,
        }
      : null;
  }

  async putThumbnail(username: string, blob: Blob, uploadId: string) {
    this.thumbnails.set(username, {blob, uploadId});
    return {uri: this.uriFor(username, uploadId), bytes: blob.size, uploadId};
  }

  async deleteThumbnail(username: string) {
    this.thumbnails.delete(username);
  }

  async listThumbnailSizes() {
    return Object.fromEntries(
      [...this.thumbnails].map(([username, thumbnail]) => [
        username,
        thumbnail.blob.size,
      ]),
    );
  }
}

const profile: UserProfileResponse = {
  profileId: 'id-ana',
  username: 'ana',
  alias: 'Ana',
  description: 'Bio pública',
  state: 'ONLINE',
  statusText: 'Hola',
  metadata: {
    createdAt: '2024-01-01T00:00:00.000Z',
    updatedAt: '2024-01-01T00:00:00.000Z',
    deletedAt: null,
  },
};

const crop: AvatarCrop = {
  width: 800,
  height: 600,
  centerX: 5000,
  centerY: 5000,
  radius: 8000,
};

const thumbnail = (
  overrides: Partial<AvatarThumbnailResponse> = {},
): AvatarThumbnailResponse => ({
  uploadId: 'upload-1',
  url: 'https://images.example/ana-thumb',
  expiresAt: '2026-10-16T21:05:00Z',
  width: 128,
  height: 128,
  crop,
  fallbackColor: '#123456',
  ...overrides,
});

function setup(
  request: (path: string) => Promise<unknown>,
  uriFor?: (username: string, uploadId: string) => string,
) {
  const storage = new MemoryPublicProfileStorage(uriFor);
  const cache = new PublicProfileCache(storage);
  const client = {request: jest.fn(request)} as unknown as ApiClient;
  const repository = new HttpPublicProfileRepository(client, cache);
  return {repository, storage, cache, client};
}

afterEach(() => {
  jest.restoreAllMocks();
});

it('el resumen liviano consulta perfil y miniatura, sin pedir el avatar completo', async () => {
  const fetchMock = jest.fn().mockResolvedValue({
    ok: true,
    blob: async () => ({size: 42, type: 'image/webp'}) as Blob,
  });
  global.fetch = fetchMock;
  const {repository, storage, client} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail() : profile,
  );

  const summary = await repository.getProfileSummary('ANA');

  expect(summary).toMatchObject({
    username: 'ana',
    alias: 'Ana',
    description: 'Bio pública',
    state: 'online',
    fallbackColor: '#123456',
    avatarUploadId: 'upload-1',
    avatarCrop: crop,
    thumbnailUri: 'memory:ana',
  });
  expect(client.request).toHaveBeenCalledTimes(2);
  expect(client.request).toHaveBeenCalledWith('/api/v1/users/profiles/ana', {
    auth: true,
  });
  expect(client.request).toHaveBeenCalledWith(
    '/api/v1/users/profiles/ana/avatar/thumbnail',
    {auth: true},
  );
  expect(client.request).not.toHaveBeenCalledWith(
    '/api/v1/users/profiles/ana/avatar',
    expect.anything(),
  );
  expect(fetchMock).toHaveBeenCalledWith('https://images.example/ana-thumb');
  expect(storage.thumbnails.get('ana')).toMatchObject({uploadId: 'upload-1'});
  expect(JSON.stringify(storage.profiles.get('ana'))).not.toContain(
    'images.example',
  );
});

it('comparte la primera lectura de TN al reabrir y conserva sus bytes mientras esté vigente', async () => {
  const originalFetch = global.fetch;
  const download = jest.fn().mockResolvedValue({
    ok: true,
    blob: async () => new Blob(['tn']),
  });
  global.fetch = download;
  const {repository, client} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail() : profile,
  );
  try {
    const summary = repository.getProfileSummary('ANA');
    await expect(
      repository.reconcileThumbnailFor('ana', undefined, true),
    ).resolves.toEqual({
      status: 'success',
    });
    await expect(summary).resolves.toMatchObject({thumbnailUri: 'memory:ana'});
    await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
      thumbnailUri: 'memory:ana',
    });

    const thumbnailRequests = jest
      .mocked(client.request)
      .mock.calls.filter(([path]) => path.endsWith('/avatar/thumbnail'));
    expect(thumbnailRequests).toHaveLength(1);
    expect(download).toHaveBeenCalledTimes(1);
  } finally {
    repository.dispose();
    global.fetch = originalFetch;
  }
});

it('la apertura pide el avatar completo y conserva la miniatura en caché', async () => {
  global.fetch = jest.fn().mockResolvedValue({
    ok: true,
    blob: async () => ({size: 42, type: 'image/webp'}) as Blob,
  });
  const avatar = {
    uploadId: 'upload-1',
    url: 'https://storage.example/ana-full',
    expiresAt: '2026-10-16T21:05:00Z',
    fallbackColor: '#123456',
    crop,
  };
  const {repository, storage, client} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) return thumbnail();
    if (path.endsWith('/avatar')) return avatar;
    return profile;
  });

  const opened = await repository.getProfile('ana');

  expect(opened).toMatchObject({
    username: 'ana',
    alias: 'Ana',
    photo: 'https://storage.example/ana-full',
    fallbackColor: '#123456',
    avatarCrop: crop,
  });
  expect(client.request).toHaveBeenCalledTimes(3);
  expect(storage.thumbnails.get('ana')).toMatchObject({uploadId: 'upload-1'});
  expect(JSON.stringify(storage.profiles.get('ana'))).not.toContain(
    'storage.example',
  );
});

it('sin miniatura servible conserva el perfil y usa el color de respaldo', async () => {
  global.fetch = jest.fn();
  const {repository} = setup(async path =>
    path.endsWith('/avatar/thumbnail')
      ? thumbnail({
          url: null,
          expiresAt: null,
          width: null,
          height: null,
          uploadId: null,
          crop: null,
        })
      : profile,
  );

  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    alias: 'Ana',
    avatarUploadId: null,
    avatarCrop: null,
    thumbnailUri: null,
  });
  expect(global.fetch).not.toHaveBeenCalled();
});

it('si falla el endpoint de miniatura el resumen sigue disponible', async () => {
  const {repository} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) throw new Error('503');
    return profile;
  });

  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    alias: 'Ana',
    fallbackColor: '#5865F2',
    thumbnailUri: null,
  });
});

it('usa la URL firmada solo en la respuesta si no puede guardar los bytes', async () => {
  global.fetch = jest.fn().mockRejectedValue(new Error('sin red'));
  const {repository, storage} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail() : profile,
  );

  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    thumbnailUri: 'https://images.example/ana-thumb',
  });
  expect(storage.thumbnails.has('ana')).toBe(false);
  expect(JSON.stringify(storage.profiles.get('ana'))).not.toContain(
    'images.example',
  );
});

it('reemplaza los bytes cuando cambia el uploadId al vencer el plazo', async () => {
  const now = Date.now();
  const clock = jest.spyOn(Date, 'now').mockReturnValue(now);
  global.fetch = jest.fn().mockResolvedValue({
    ok: true,
    blob: async () => ({size: 42, type: 'image/webp'}) as Blob,
  });
  let uploadId = 'upload-1';
  const {repository, storage} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail({uploadId}) : profile,
  );

  await repository.getProfileSummary('ana');
  uploadId = 'upload-2';
  clock.mockReturnValue(now + 3 * 60 * 60 * 1_000);
  await repository.getProfileSummary('ana');

  expect(storage.thumbnails.get('ana')).toMatchObject({uploadId: 'upload-2'});
});

it('no reutiliza la miniatura anterior si cambió el avatar aunque falle la descarga', async () => {
  global.fetch = jest.fn().mockRejectedValue(new Error('sin red'));
  const {repository, cache, storage} = setup(async path =>
    path.endsWith('/avatar/thumbnail')
      ? thumbnail({
          uploadId: 'upload-2',
          url: 'https://images.example/ana-nueva',
        })
      : profile,
  );
  await cache.forUser('ana').saveProfile({
    username: 'ana',
    profileId: 'profile-ana',
    alias: 'Ana',
    description: '',
    state: 'online',
    statusText: '',
    createdAt: '2024-01-01T00:00:00.000Z',
    fallbackColor: '#123456',
    avatarUploadId: 'upload-1',
    avatarCrop: null,
  });
  await cache.forUser('ana').saveThumbnail({size: 42} as Blob, 'upload-1');

  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    avatarUploadId: 'upload-2',
    thumbnailUri: 'https://images.example/ana-nueva',
  });
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('ante un fallo de red devuelve la copia local para listas', async () => {
  const {repository, cache} = setup(async () => {
    throw new Error('sin red');
  });
  await cache.forUser('ana').saveProfile({
    username: 'ana',
    profileId: 'profile-ana',
    alias: 'Alias local',
    description: '',
    state: 'idle',
    statusText: '',
    createdAt: '2024-01-01T00:00:00.000Z',
    fallbackColor: '#ABCDEF',
    avatarUploadId: 'upload-1',
    avatarCrop: null,
  });

  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    alias: 'Alias local',
    state: 'idle',
    fallbackColor: '#ABCDEF',
  });
});

it('la apertura de perfil propaga el error del perfil aunque exista caché', async () => {
  const {repository, cache} = setup(async () => {
    throw new Error('profile unavailable');
  });
  await cache.forUser('ana').saveProfile({
    username: 'ana',
    profileId: 'profile-ana',
    alias: 'Alias local',
    description: '',
    state: 'idle',
    statusText: '',
    createdAt: '2024-01-01T00:00:00.000Z',
    fallbackColor: '#ABCDEF',
    avatarUploadId: null,
    avatarCrop: null,
  });

  await expect(repository.getProfile('ana')).rejects.toThrow(
    'profile unavailable',
  );
});

it('comparte consultas y descarga cuando varias superficies piden el mismo username', async () => {
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  const {repository, client} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail() : profile,
  );
  const results = await Promise.all([
    repository.getProfileSummary('ANA'),
    repository.getProfileSummary('ana'),
    repository.getProfileSummary('Ana'),
  ]);
  expect(client.request).toHaveBeenCalledTimes(2);
  expect(global.fetch).toHaveBeenCalledTimes(1);
  expect(results[0]).toEqual(results[1]);
});

it('reutiliza los bytes locales del mismo uploadId sin otra descarga', async () => {
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  const {repository} = setup(async path =>
    path.endsWith('/avatar/thumbnail') ? thumbnail() : profile,
  );
  await repository.getProfileSummary('ana');
  await expect(repository.getProfileSummary('ana')).resolves.toMatchObject({
    thumbnailUri: 'memory:ana',
  });
  expect(global.fetch).toHaveBeenCalledTimes(1);
});

it('una respuesta explícita sin avatar no restaura una TN anterior al abrir el perfil', async () => {
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  let removed = false;
  const {repository, storage} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) return thumbnail();
    if (path.endsWith('/avatar'))
      return removed
        ? {
            uploadId: null,
            url: null,
            crop: null,
            expiresAt: null,
            fallbackColor: '#123456',
          }
        : {
            uploadId: 'upload-1',
            url: 'https://images.example/full',
            crop,
            fallbackColor: '#123456',
          };
    return profile;
  });
  await repository.getProfileSummary('ana');
  removed = true;
  await expect(repository.getProfile('ana')).resolves.toMatchObject({
    photo: '',
    avatarUploadId: null,
    avatarCrop: null,
  });
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('no asocia al avatar nuevo la miniatura de una respuesta anterior', async () => {
  global.fetch = jest.fn();
  const {repository, storage} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail'))
      return thumbnail({uploadId: 'old-upload'});
    if (path.endsWith('/avatar'))
      return {
        uploadId: 'new-upload',
        url: 'https://images.example/new-full',
        crop,
        fallbackColor: '#123456',
      };
    return profile;
  });
  await expect(repository.getProfile('ana')).resolves.toMatchObject({
    avatarUploadId: 'new-upload',
    photo: 'https://images.example/new-full',
  });
  expect(global.fetch).not.toHaveBeenCalled();
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('una respuesta TN anterior no restaura el avatar eliminado por una apertura posterior', async () => {
  global.fetch = jest.fn();
  let releaseOld!: (value: UserProfileResponse) => void;
  let startedOld!: () => void;
  const started = new Promise<void>(resolve => {
    startedOld = resolve;
  });
  const oldProfile = new Promise<UserProfileResponse>(resolve => {
    releaseOld = resolve;
  });
  let profileCalls = 0;
  let thumbnailCalls = 0;
  const {repository, cache} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail'))
      return thumbnailCalls++ === 0
        ? thumbnail()
        : thumbnail({uploadId: null, url: null, crop: null});
    if (path.endsWith('/avatar'))
      return {uploadId: null, url: null, crop: null, fallbackColor: '#123456'};
    if (profileCalls++ === 0) {
      startedOld();
      return oldProfile;
    }
    return {...profile, alias: 'Perfil actual'};
  });
  const previous = repository.getProfileSummary('ana');
  await started;
  await repository.getProfile('ana');
  releaseOld(profile);
  await expect(previous).resolves.toMatchObject({
    alias: 'Perfil actual',
    avatarUploadId: null,
    thumbnailUri: null,
  });
  await expect(cache.forUser('ana').get()).resolves.toMatchObject({
    alias: 'Perfil actual',
    avatarUploadId: null,
  });
  expect(global.fetch).not.toHaveBeenCalled();
});

function realtimeSession(controller = new AbortController()) {
  return {
    signal: controller.signal,
    isActive: () => !controller.signal.aborted,
    commit: (write: () => void) => {
      if (controller.signal.aborted) return false;
      write();
      return true;
    },
  };
}

it('el aviso guarda una TN sin perfil y usa el upload y recorte vigentes del endpoint', async () => {
  const {repository, client, storage} = setup(async () =>
    thumbnail({uploadId: 'actual'}),
  );
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  const session = realtimeSession();

  await expect(
    repository.refreshThumbnail(
      {username: 'ana', uploadId: 'atrasado'},
      session,
    ),
  ).resolves.toEqual({status: 'success'});

  expect(client.request).toHaveBeenCalledTimes(1);
  expect(client.request).toHaveBeenCalledWith(
    '/api/v1/users/profiles/ana/avatar/thumbnail',
    {auth: true},
  );
  expect(global.fetch).toHaveBeenCalledWith(thumbnail().url, {
    signal: session.signal,
  });
  expect(storage.profiles.get('ana')?.profile).toBeUndefined();
  expect(storage.thumbnails.get('ana')).toMatchObject({uploadId: 'actual'});
  expect(repository.summaryFor('ana').thumbnail.value).toMatchObject({
    avatarUploadId: 'actual',
    avatarCrop: crop,
    thumbnailUri: 'memory:ana',
  });
});

it('una respuesta tardia de perfil conserva los bytes y la proyeccion del aviso', async () => {
  let resolveProfile!: (value: UserProfileResponse) => void;
  let started!: () => void;
  const profileStarted = new Promise<void>(resolve => {
    started = resolve;
  });
  const pendingProfile = new Promise<UserProfileResponse>(resolve => {
    resolveProfile = resolve;
  });
  let uploadId = 'anterior';
  const {repository, storage} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) return thumbnail({uploadId});
    started();
    return pendingProfile;
  });
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  const pending = repository.refreshSummary('ana');
  await profileStarted;

  uploadId = 'actual';
  await repository.refreshThumbnail(
    {username: 'ana', uploadId},
    realtimeSession(),
  );
  resolveProfile(profile);
  await pending;

  expect(storage.thumbnails.get('ana')).toMatchObject({uploadId});
  expect(repository.summaryFor('ana').store.value.value).toMatchObject({
    alias: profile.alias,
    avatarUploadId: uploadId,
    thumbnailUri: 'memory:ana',
  });
});

it('al cerrar la sesion durante la descarga descarta los bytes y la publicacion', async () => {
  const {repository, storage} = setup(async () => thumbnail());
  const controller = new AbortController();
  global.fetch = jest.fn().mockImplementation(async () => {
    controller.abort();
    return {ok: true, blob: async () => ({size: 42}) as Blob};
  });

  await expect(
    repository.refreshThumbnail(
      {username: 'ana', uploadId: 'upload-1'},
      realtimeSession(controller),
    ),
  ).resolves.toEqual({status: 'cancelled'});
  expect(storage.thumbnails.has('ana')).toBe(false);
  expect(repository.summaryFor('ana').thumbnail.value).toBeNull();
});

it('revalida los bytes con el mismo uploadId y conserva la copia si falla la descarga', async () => {
  const {repository, storage} = setup(async () => thumbnail());
  const first = {size: 10} as Blob;
  const second = {size: 20} as Blob;
  global.fetch = jest
    .fn()
    .mockResolvedValueOnce({ok: true, blob: async () => first})
    .mockResolvedValueOnce({ok: true, blob: async () => second})
    .mockRejectedValueOnce(new Error('sin red'));
  const notice = {username: 'ana', uploadId: 'upload-1'};
  const session = realtimeSession();

  await repository.refreshThumbnail(notice, session);
  await repository.refreshThumbnail(notice, session);
  await expect(repository.refreshThumbnail(notice, session)).rejects.toThrow(
    'sin red',
  );

  expect(storage.thumbnails.get('ana')?.blob).toBe(second);
});

it('el aviso espera un cupo cuando el catalogo esta atendiendo cuatro usuarios', async () => {
  let release!: () => void;
  let started!: () => void;
  const blocked = new Promise<void>(resolve => {
    release = resolve;
  });
  const profilesStarted = new Promise<void>(resolve => {
    started = resolve;
  });
  let profilesInFlight = 0;
  const {repository, client} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) return thumbnail({url: null});
    profilesInFlight += 1;
    if (profilesInFlight === 4) started();
    await blocked;
    return profile;
  });
  const summaries = repository.refreshSummaries([
    'uno',
    'dos',
    'tres',
    'cuatro',
  ]);
  await profilesStarted;
  const refreshed = repository.refreshThumbnail(
    {username: 'ana', uploadId: 'upload-1'},
    realtimeSession(),
  );
  expect(client.request).not.toHaveBeenCalledWith(
    '/api/v1/users/profiles/ana/avatar/thumbnail',
    expect.anything(),
  );
  release();
  await summaries;
  await expect(refreshed).resolves.toEqual({status: 'success'});
});

it('refresca metadata y lee avatar original por separado sin alterar la TN', async () => {
  const {repository, client, storage} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail')) return thumbnail();
    if (path.endsWith('/avatar'))
      return {uploadId: 'original', url: 'https://images.example/original'};
    return {...profile, alias: 'Alias actualizado'};
  });
  const blob = {size: 42} as Blob;
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => blob});
  await repository.refreshThumbnailFor('ana');
  jest.mocked(client.request).mockClear();

  await expect(repository.refreshProfileMetadata('ANA')).resolves.toMatchObject(
    {alias: 'Alias actualizado'},
  );
  expect(client.request).toHaveBeenCalledTimes(1);
  expect(client.request).toHaveBeenCalledWith('/api/v1/users/profiles/ana', {
    auth: true,
  });
  expect(repository.summaryFor('ana').store.value.value).toMatchObject({
    alias: 'Alias actualizado',
    avatarUploadId: 'upload-1',
    avatarCrop: crop,
    thumbnailUri: 'memory:ana',
  });

  await expect(repository.getAvatar('ANA')).resolves.toMatchObject({
    uploadId: 'original',
  });
  expect(client.request).toHaveBeenCalledTimes(2);
  expect(client.request).toHaveBeenLastCalledWith(
    '/api/v1/users/profiles/ana/avatar',
    {auth: true},
  );
  expect(storage.thumbnails.get('ana')?.blob).toBe(blob);
});

it('una lectura coordinada tardia actualiza la TN y conserva la metadata confirmada por separado', async () => {
  let resolveProfile!: (value: UserProfileResponse) => void;
  let started!: () => void;
  const profileStarted = new Promise<void>(resolve => {
    started = resolve;
  });
  const pendingProfile = new Promise<UserProfileResponse>(resolve => {
    resolveProfile = resolve;
  });
  let metadataCalls = 0;
  const {repository, storage} = setup(async path => {
    if (path.endsWith('/avatar/thumbnail'))
      return thumbnail({uploadId: 'tn-vigente'});
    metadataCalls += 1;
    if (metadataCalls === 1) {
      started();
      return pendingProfile;
    }
    return {...profile, alias: 'Alias vigente'};
  });
  global.fetch = jest
    .fn()
    .mockResolvedValue({ok: true, blob: async () => ({size: 42}) as Blob});
  const summary = repository.refreshSummary('ana');
  await profileStarted;

  await repository.refreshProfileMetadata('ana');
  resolveProfile({...profile, alias: 'Alias anterior'});
  await summary;

  expect(storage.thumbnails.get('ana')?.uploadId).toBe('tn-vigente');
  expect(repository.summaryFor('ana').store.value.value).toMatchObject({
    alias: 'Alias vigente',
    avatarUploadId: 'tn-vigente',
  });
});

it('recupera una TN cuyo aviso se perdio y actualiza la vista y la cache mediante HTTP', async () => {
  jest.useFakeTimers();
  const originalFetch = global.fetch;
  const firstId = '6634b01a-e92e-4c91-b84a-7165dd1d0517';
  const nextId = 'ce030bdc-1699-4056-927f-2ea74d8e0cbb';
  const firstBlob = new Blob(['primera TN']);
  const nextBlob = new Blob(['TN actualizada sin aviso']);
  let response = thumbnail({
    uploadId: firstId,
    url: 'https://images.example/first',
  });
  const {repository, storage, cache, client} = setup(
    async () => response,
    (_, uploadId) => `memory:${uploadId}`,
  );
  const download = jest.fn(async (url: string) => ({
    ok: true,
    blob: async () =>
      url === 'https://images.example/first' ? firstBlob : nextBlob,
  }));
  global.fetch = download as unknown as typeof fetch;
  const wire: WebSocketLike = {
    send: jest.fn(),
    close: jest.fn(),
    onopen: null,
    onmessage: null,
    onclose: null,
    onerror: null,
  };
  const createRuntime = () =>
    new ReactiveMessagingSocket({
      baseUrl: 'https://gateway.example',
      getAccessToken: () => 'test-token',
      refreshSession: async () => undefined,
      createSocket: () => wire,
    });
  const createPipeline = (source: RealtimeEventSource) => {
    const factory = new RealtimeCommandFactory(
      new FrameHandlerRegistry([
        thumbnailRefreshRegistration('mateo'),
        thumbnailReconcileRegistration,
      ]),
    );
    const executor = new RealtimeCommandExecutor<ThumbnailRefreshContext>(
      systemRealtimeScheduler,
      session => ({
        session,
        clock: systemRealtimeScheduler,
        thumbnails: repository,
        reconcileThumbnail: repository.reconcileThumbnailFor.bind(repository),
      }),
    );
    return new RealtimeCommandPipeline(source, factory, executor);
  };
  function ThumbnailView() {
    const current = usePublicThumbnail('ana');
    return <Text testID="tn-visible">{current?.thumbnailUri}</Text>;
  }

  try {
    const view = await render(
      <RealtimeProvider
        createRuntime={createRuntime}
        createPipeline={createPipeline}>
        <ProfileProvider repository={null} publicProfiles={repository}>
          <ThumbnailView />
        </ProfileProvider>
      </RealtimeProvider>,
    );
    const emit = (frame: object) =>
      wire.onmessage?.({data: JSON.stringify(frame)});
    await act(async () => {
      emit({type: 'ready'});
      await jest.advanceTimersByTimeAsync(1000);
      await repository.refreshThumbnailFor('ana');
      await jest.advanceTimersByTimeAsync(250);
    });
    expect(screen.getByTestId('tn-visible')).toHaveTextContent(
      `memory:${firstId}`,
    );

    // El backend cambia, pero el navegador no recibe el segundo frame.
    response = thumbnail({
      uploadId: nextId,
      url: 'https://images.example/next',
    });
    await act(async () => {
      emit({type: 'thumbnail-refresh', username: 'ana', uploadId: nextId});
      await jest.advanceTimersByTimeAsync(300_000);
    });
    expect(client.request).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('tn-visible')).toHaveTextContent(
      `memory:${firstId}`,
    );

    await act(async () => {
      await jest.advanceTimersByTimeAsync(
        3 * 60 * 60 * 1_000 - 300_000 - 1000 + 250,
      );
    });
    expect(screen.getByTestId('tn-visible')).toHaveTextContent(
      `memory:${nextId}`,
    );
    expect(jest.mocked(client.request).mock.calls).toEqual([
      ['/api/v1/users/profiles/ana/avatar/thumbnail', {auth: true}],
      ['/api/v1/users/profiles/ana/avatar/thumbnail', {auth: true}],
    ]);
    expect(download.mock.calls.map(([url]) => url)).toEqual([
      'https://images.example/first',
      'https://images.example/next',
    ]);
    expect(storage.thumbnails.get('ana')).toEqual({
      blob: nextBlob,
      uploadId: nextId,
    });
    await expect(cache.forUser('ana').getThumbnail()).resolves.toMatchObject({
      avatarUploadId: nextId,
      thumbnailUri: `memory:${nextId}`,
    });
    await view.unmount();
    await act(async () => {
      await jest.advanceTimersByTimeAsync(600_000);
    });
    expect(client.request).toHaveBeenCalledTimes(2);
  } finally {
    repository.dispose();
    global.fetch = originalFetch;
    jest.useRealTimers();
  }
});
