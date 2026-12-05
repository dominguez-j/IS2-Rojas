import {ProfileCache, profilesToEvict} from '../ProfileCache';
import type {
  SessionSnapshot,
  SessionStorage,
  StoredAvatar,
} from '../CacheStore';

class MemorySessionStorage implements SessionStorage {
  sessions = new Map<string, SessionSnapshot>();
  avatars = new Map<string, StoredAvatar>();

  async getSession(username: string) {
    return this.sessions.get(username) ?? null;
  }
  async listSessions() {
    return [...this.sessions.values()];
  }
  async putSession(snapshot: SessionSnapshot) {
    this.sessions.set(snapshot.username, snapshot);
  }
  async deleteSession(username: string) {
    this.sessions.delete(username);
  }
  async deleteAccount(username: string) {
    this.avatars.delete(username);
    this.sessions.delete(username);
  }
  async getAvatar(username: string) {
    return this.avatars.get(username) ?? null;
  }
  async putAvatar(username: string, blob: Blob, uploadId?: string) {
    const avatar = {uri: `memory:${username}`, bytes: blob.size, uploadId};
    this.avatars.set(username, avatar);
    return avatar;
  }
  async deleteAvatar(username: string) {
    this.avatars.delete(username);
  }
  async listAvatarSizes() {
    return Object.fromEntries(
      [...this.avatars].map(([username, avatar]) => [username, avatar.bytes]),
    );
  }
}

const profile = (username: string) => ({
  username,
  alias: username,
  description: `Descripción de ${username}`,
  state: 'idle' as const,
  fallbackColor: '#123456',
});

it('compone metadatos y avatar sin mezclar perfiles de cuentas distintas', async () => {
  const storage = new MemorySessionStorage();
  const session = new ProfileCache(storage);
  const ana = session.forUser('ANA');
  const bob = session.forUser('bob');
  await ana.saveProfile(profile('ana'));
  await bob.saveProfile(profile('bob'));
  await ana.saveAvatar({size: 100} as Blob);

  expect(await ana.get()).toEqual({...profile('ana'), photo: 'memory:ana'});
  expect(await bob.get()).toEqual({...profile('bob'), photo: null});
  await ana.removeAvatar();
  expect(await ana.get()).toEqual({...profile('ana'), photo: null});
  expect(await bob.get()).toEqual({...profile('bob'), photo: null});
});

it('conserva el recorte en el perfil compacto al volver a leer la caché', async () => {
  const storage = new MemorySessionStorage();
  const crop = {
    width: 800,
    height: 600,
    centerX: 5000,
    centerY: 5000,
    radius: 8000,
  };
  const cache = new ProfileCache(storage).forUser('ana');
  await cache.saveProfile({...profile('ana'), avatarCrop: crop});
  await cache.saveAvatar({size: 100} as Blob);

  expect(await new ProfileCache(storage).forUser('ana').get()).toEqual({
    ...profile('ana'),
    avatarCrop: crop,
    photo: 'memory:ana',
  });
});

it('descarta una entrada persistida inválida antes de entregarla como perfil', async () => {
  const storage = new MemorySessionStorage();
  storage.sessions.set('ana', {
    username: 'ana',
    lastUsed: 1,
    profile: {...profile('ana'), state: 'unknown'} as unknown as ReturnType<
      typeof profile
    >,
  });

  expect(await new ProfileCache(storage).forUser('ana').get()).toBeNull();
});

it('lee entradas anteriores sin descripción y valida las nuevas', async () => {
  const storage = new MemorySessionStorage();
  const {description: _description, ...legacyProfile} = profile('ana');
  storage.sessions.set('ana', {
    username: 'ana',
    lastUsed: 1,
    profile: legacyProfile as SessionSnapshot['profile'],
  });
  const cache = new ProfileCache(storage).forUser('ana');

  expect(await cache.get()).toEqual({
    ...legacyProfile,
    description: '',
    photo: null,
  });
  await cache.saveProfile(profile('ana'));
  expect(await cache.get()).toEqual({...profile('ana'), photo: null});
});

it('no conserva avatares sin metadatos de una cuenta', async () => {
  const storage = new MemorySessionStorage();
  const session = new ProfileCache(storage);
  expect(
    await session.forUser('ana').saveAvatar({size: 100} as Blob),
  ).toBeNull();
  storage.avatars.set('orphan', {uri: 'memory:orphan', bytes: 100});
  await session.forUser('ana').saveProfile(profile('ana'));
  expect(await storage.getAvatar('orphan')).toBeNull();
});

it('limpia juntos los dos niveles de la cuenta más antigua al superar el límite', async () => {
  const storage = new MemorySessionStorage();
  const session = new ProfileCache(storage, 1500);
  const old = session.forUser('old');
  const recent = session.forUser('recent');
  await old.saveProfile(profile('old'));
  await old.saveAvatar({size: 650} as Blob);
  await recent.saveProfile(profile('recent'));
  await recent.saveAvatar({size: 650} as Blob);

  expect(await old.get()).toBeNull();
  expect(await storage.getAvatar('old')).toBeNull();
  expect(await recent.get()).toEqual({
    ...profile('recent'),
    photo: 'memory:recent',
  });
});

it('con 50 MB descarta primero las cuentas menos usadas', () => {
  const entry = (username: string, lastUsed: number): SessionSnapshot => ({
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
    accounts.map(account => [account.username, 10_000_000]),
  );
  expect(profilesToEvict(accounts, sizes)).toEqual(['old', 'middle']);
});

it('un perfil leído recientemente permanece cuando se desaloja otra cuenta', async () => {
  const storage = new MemorySessionStorage();
  const cache = new ProfileCache(storage, 1_700);
  for (const username of ['old', 'middle']) {
    await cache.forUser(username).saveProfile(profile(username));
    await cache.forUser(username).saveAvatar({size: 500} as Blob);
  }
  expect(await cache.forUser('old').get()).not.toBeNull();
  await cache.forUser('new').saveProfile(profile('new'));
  await cache.forUser('new').saveAvatar({size: 500} as Blob);
  expect(await cache.forUser('old').get()).not.toBeNull();
  expect(await cache.forUser('middle').get()).toBeNull();
});

it('descarta recortes corruptos persistidos y conserva compatibles las entradas sin recorte', async () => {
  const storage = new MemorySessionStorage();
  storage.sessions.set('ana', {
    username: 'ana',
    lastUsed: 1,
    profile: {
      ...profile('ana'),
      avatarCrop: {
        width: 800,
        height: 600,
        centerX: 0,
        centerY: 5000,
        radius: 8000,
      },
    },
  });
  expect(await new ProfileCache(storage).forUser('ana').get()).toBeNull();
  await new ProfileCache(storage).forUser('bob').saveProfile(profile('bob'));
  expect(await new ProfileCache(storage).forUser('bob').get()).toMatchObject({
    username: 'bob',
    photo: null,
  });
});

it('retiene cinco cuentas y expulsa los bytes y los dos IDs de la cuenta más antigua', async () => {
  const storage = new MemorySessionStorage();
  const cache = new ProfileCache(storage);
  const old = cache.forUser('ana');
  await old.saveProfile(profile('ana'));
  await old.saveAvatar({size: 50} as Blob);
  await old.saveAvatarAttempt(
    {
      uploadId: 'nuevo',
      confirmedUploadId: 'anterior',
      crop: null,
      visible: true,
      nextCheckAt: 1000,
    },
    {size: 100} as Blob,
  );

  expect((await old.readAvatarAttempt())?.uri).toBe('memory:ana');
  expect(storage.avatars.size).toBe(1);
  expect((await storage.getAvatar('ana'))?.uploadId).toBe('nuevo');
  for (const username of ['bob', 'carol', 'dan', 'eve', 'ivan'])
    await cache.forUser(username).saveProfile(profile(username));

  expect(storage.sessions.size).toBe(5);
  expect(await old.readAvatarAttempt()).toBeNull();
  expect(await storage.getAvatar('ana')).toBeNull();
});
