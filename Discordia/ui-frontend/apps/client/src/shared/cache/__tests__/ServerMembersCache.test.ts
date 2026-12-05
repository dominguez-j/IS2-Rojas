import {
  ServerMembersCache,
  type ServerMembersSnapshot,
  type ServerMembersStorage,
} from '../ServerMembersCache';

class MemoryStorage implements ServerMembersStorage {
  entries = new Map<string, unknown>();
  async get(key: string) {
    return this.entries.get(key);
  }
  async list() {
    return [...this.entries.values()];
  }
  async put(key: string, value: ServerMembersSnapshot) {
    this.entries.set(key, value);
  }
  async remove(key: string) {
    this.entries.delete(key);
  }
}
const members = [{username: 'ana', roles: ['Admin'], joinedAt: '2026-01-01'}];

it('aísla la pertenencia por cuenta y servidor, normalizando la cuenta', async () => {
  const cache = new ServerMembersCache(new MemoryStorage());
  await cache.forAccount('Mateo').save('s1', members);
  expect(await cache.forAccount('mateo').get('s1')).toEqual(members);
  expect(await cache.forAccount('otra').get('s1')).toBeNull();
  expect(await cache.forAccount('mateo').get('s2')).toBeNull();
  await cache.forAccount('mateo').save('s2', []);
  expect(await cache.forAccount('mateo').get('s2')).toEqual([]);
});

it('persiste pertenencia sin perfiles, fotos ni URLs, y elimina solo el miembro indicado', async () => {
  const storage = new MemoryStorage();
  const access = new ServerMembersCache(storage).forAccount('mateo');
  await access.save('s1', [
    {
      ...members[0]!,
      photo: 'private-photo',
      alias: 'private-alias',
    } as (typeof members)[number],
    {username: 'bea', roles: []},
  ]);
  expect(JSON.stringify(await storage.list())).not.toContain('private-');
  await access.removeMember('s1', 'ANA');
  expect(await access.get('s1')).toEqual([{username: 'bea', roles: []}]);
  await access.remove('s1');
  expect(await access.get('s1')).toBeNull();
});

it('descarta datos corruptos y recupera operaciones después de un fallo de almacenamiento', async () => {
  const storage = new MemoryStorage();
  storage.entries.set(JSON.stringify(['mateo', 's1']), {members: 'invalid'});
  const cache = new ServerMembersCache(storage);
  expect(await cache.forAccount('mateo').get('s1')).toBeNull();
  const put = jest
    .spyOn(storage, 'put')
    .mockRejectedValueOnce(new Error('quota'));
  await expect(cache.forAccount('mateo').save('s1', members)).rejects.toThrow(
    'quota',
  );
  await cache.forAccount('mateo').save('s1', members);
  expect(await cache.forAccount('mateo').get('s1')).toEqual(members);
  put.mockRestore();
});

it('evicta la lista menos recientemente usada al superar el presupuesto lógico', async () => {
  const now = jest.spyOn(Date, 'now');
  const storage = new MemoryStorage();
  const cache = new ServerMembersCache(storage, 650);
  const access = cache.forAccount('a');
  now.mockReturnValue(1);
  await access.save('s1', members);
  now.mockReturnValue(2);
  await access.save('s2', members);
  now.mockReturnValue(3);
  await access.get('s1');
  now.mockReturnValue(4);
  await access.save('s3', members);
  expect(await access.get('s2')).toBeNull();
  expect(await access.get('s1')).toEqual(members);
  expect(await access.get('s3')).toEqual(members);
  now.mockRestore();
});

it('shares a bounded live window by account and server and removes revoked members from it', async () => {
  const owner = new ServerMembersCache(new MemoryStorage());
  const access = owner.forAccount('Mateo');
  const all = Array.from({length: 90}, (_, i) => ({
    username: 'user-' + i,
    roles: [],
  }));
  const directory = access.directory!(
    's1',
    async () => all,
    () => false,
  );
  await directory.refresh();
  expect(directory.window.value.items).toHaveLength(30);
  expect(
    owner.forAccount('mateo').directory!(
      's1',
      async () => all,
      () => false,
    ),
  ).toBe(directory);
  expect(
    owner.forAccount('other').directory!(
      's1',
      async () => [],
      () => false,
    ),
  ).not.toBe(directory);
  await directory.move('forward');
  expect(directory.window.value.items).toHaveLength(50);
  await access.removeMember('s1', 'USER-1');
  expect(
    directory.window.value.items.some(item => item.username === 'user-1'),
  ).toBe(false);
  await access.remove('s1');
  expect(directory.window.value.items).toEqual([]);
});

it('uses a separate byte budget per account', async () => {
  const storage = new MemoryStorage();
  const owner = new ServerMembersCache(storage, 400);
  await owner.forAccount('one').save('s1', members);
  await owner.forAccount('two').save('s1', members);
  expect(await owner.forAccount('one').get('s1')).toEqual(members);
  expect(await owner.forAccount('two').get('s1')).toEqual(members);
});

it('retains own membership for moderation when the account is outside the visible window', async () => {
  const access = new ServerMembersCache(new MemoryStorage()).forAccount(
    'mateo',
  );
  const all = [
    ...Array.from({length: 80}, (_, i) => ({username: 'user-' + i, roles: []})),
    {username: 'mateo', roles: ['Admin']},
  ];
  const directory = access.directory!(
    's1',
    async () => all,
    () => false,
  );
  await directory.refresh();
  expect(
    directory.window.value.items.some(item => item.username === 'mateo'),
  ).toBe(false);
  expect(directory.ownMember.value?.roles).toEqual(['Admin']);
  await directory.invalidate();
  expect(directory.ownMember.value).toBeNull();
});

it('cleans missing server memberships, including cold snapshots, without crossing accounts', async () => {
  const storage = new MemoryStorage();
  const owner = new ServerMembersCache(storage);
  await owner.forAccount('me').save('gone', members);
  await owner.forAccount('me').save('kept', members);
  await owner.forAccount('other').save('gone', members);
  const restarted = new ServerMembersCache(storage).forAccount('me');
  await restarted.removeMissing!(new Set(['kept']));
  expect(await restarted.get('gone')).toBeNull();
  expect(await restarted.get('kept')).toEqual(members);
  expect(await owner.forAccount('other').get('gone')).toEqual(members);
});
