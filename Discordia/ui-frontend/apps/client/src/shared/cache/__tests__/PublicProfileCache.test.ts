import {PublicProfileCache, publicProfilesToEvict} from '../PublicProfileCache';
import type {
  PublicProfileMetadata,
  PublicProfileSnapshot,
  PublicProfileStorage,
  StoredThumbnail,
} from '../PublicProfileCacheStore';

class MemoryPublicProfileStorage implements PublicProfileStorage {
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
          uri: `memory:${username}`,
          bytes: thumbnail.blob.size,
          uploadId: thumbnail.uploadId,
        }
      : null;
  }

  async putThumbnail(username: string, blob: Blob, uploadId: string) {
    this.thumbnails.set(username, {blob, uploadId});
    return {uri: `memory:${username}`, bytes: blob.size, uploadId};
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

const profile = (
  username: string,
  avatarUploadId: string | null = 'upload-1',
): PublicProfileMetadata => ({
  username,
  profileId: `profile-${username}`,
  alias: username,
  description: `Descripción de ${username}`,
  state: 'idle',
  statusText: '',
  createdAt: '2024-01-01T00:00:00.000Z',
  fallbackColor: '#123456',
  avatarUploadId,
  avatarCrop: null,
});

it('compone metadatos y miniatura solo cuando el uploadId coincide', async () => {
  const storage = new MemoryPublicProfileStorage();
  const cache = new PublicProfileCache(storage);
  const ana = cache.forUser('ANA');
  await ana.saveProfile(profile('ana', 'upload-1'));
  await ana.saveThumbnail({size: 100} as Blob, 'upload-1');

  expect(await ana.get()).toEqual({
    ...profile('ana'),
    thumbnailUri: 'memory:ana',
  });

  await ana.saveProfile(profile('ana', 'upload-2'));
  expect(await ana.get()).toEqual({
    ...profile('ana', 'upload-2'),
    thumbnailUri: null,
  });
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('descarta una miniatura persistida que pertenece a otro avatar', async () => {
  const storage = new MemoryPublicProfileStorage();
  storage.profiles.set('ana', {
    username: 'ana',
    lastUsed: 1,
    profile: profile('ana', 'upload-new'),
  });
  storage.thumbnails.set('ana', {
    blob: {size: 100} as Blob,
    uploadId: 'upload-old',
  });

  expect(await new PublicProfileCache(storage).forUser('ana').get()).toEqual({
    ...profile('ana', 'upload-new'),
    thumbnailUri: null,
  });
});

it('no guarda miniaturas sin metadatos ni con un uploadId distinto', async () => {
  const storage = new MemoryPublicProfileStorage();
  const ana = new PublicProfileCache(storage).forUser('ana');

  expect(await ana.saveThumbnail({size: 100} as Blob, 'upload-1')).toBeNull();
  await ana.saveProfile(profile('ana', 'upload-1'));
  expect(await ana.saveThumbnail({size: 100} as Blob, 'upload-2')).toBeNull();
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('no persiste URLs firmadas ni la foto completa en los metadatos', async () => {
  const storage = new MemoryPublicProfileStorage();
  await new PublicProfileCache(storage).forUser('ana').saveProfile({
    ...profile('ana'),
    thumbnailUri: 'https://signed.example/synthetic',
    photo: 'https://full.example/synthetic',
  } as PublicProfileMetadata);

  const persisted = JSON.stringify(storage.profiles.get('ana'));
  expect(persisted).not.toContain('http');
  expect(persisted).not.toContain('photo');
  expect(storage.profiles.get('ana')?.profile).not.toHaveProperty('url');
});

it('rechaza metadatos persistidos inválidos antes de exponerlos', async () => {
  const storage = new MemoryPublicProfileStorage();
  storage.profiles.set('ana', {
    username: 'ana',
    lastUsed: 1,
    profile: {
      ...profile('ana'),
      state: 'unknown',
    } as unknown as PublicProfileMetadata,
  });

  expect(await new PublicProfileCache(storage).forUser('ana').get()).toBeNull();
});

it('elimina perfil y miniatura cuando se quita el registro', async () => {
  const storage = new MemoryPublicProfileStorage();
  const ana = new PublicProfileCache(storage).forUser('ana');
  await ana.saveProfile(profile('ana'));
  await ana.saveThumbnail({size: 100} as Blob, 'upload-1');

  await ana.remove();

  expect(await ana.get()).toBeNull();
  expect(storage.profiles.has('ana')).toBe(false);
  expect(storage.thumbnails.has('ana')).toBe(false);
});

it('con 100 MB descarta primero los perfiles públicos menos usados', () => {
  const entry = (
    username: string,
    lastUsed: number,
  ): PublicProfileSnapshot => ({
    username,
    lastUsed,
    profile: profile(username),
  });
  const accounts = [
    entry('old', 1),
    entry('recent', 3),
    entry('middle', 2),
    entry('newest', 4),
    entry('latest', 5),
    entry('next', 6),
  ];
  const sizes = Object.fromEntries(
    accounts.map(account => [account.username, 20_000_000]),
  );

  expect(publicProfilesToEvict(accounts, sizes)).toEqual(['old', 'middle']);
});

it('limpia perfil y miniatura de la cuenta más antigua al superar el límite', async () => {
  const storage = new MemoryPublicProfileStorage();
  const cache = new PublicProfileCache(storage, 1_500);
  const old = cache.forUser('old');
  const recent = cache.forUser('recent');
  await old.saveProfile(profile('old'));
  await old.saveThumbnail({size: 650} as Blob, 'upload-1');
  await recent.saveProfile(profile('recent'));
  await recent.saveThumbnail({size: 650} as Blob, 'upload-1');

  expect(await old.get()).toBeNull();
  expect(storage.thumbnails.has('old')).toBe(false);
  expect(await recent.get()).toEqual({
    ...profile('recent'),
    thumbnailUri: 'memory:recent',
  });
});

it('un perfil leído recientemente permanece cuando se desaloja otro', async () => {
  const storage = new MemoryPublicProfileStorage();
  const cache = new PublicProfileCache(storage, 3_600);
  for (const username of ['old', 'middle']) {
    await cache.forUser(username).saveProfile(profile(username));
    await cache
      .forUser(username)
      .saveThumbnail({size: 1_000} as Blob, 'upload-1');
  }
  expect(await cache.forUser('old').get()).not.toBeNull();
  await cache.forUser('new').saveProfile(profile('new'));
  await cache.forUser('new').saveThumbnail({size: 1_000} as Blob, 'upload-1');

  expect(await cache.forUser('old').get()).not.toBeNull();
  expect(await cache.forUser('middle').get()).toBeNull();
});
