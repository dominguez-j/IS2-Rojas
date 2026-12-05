import {ServerListCache} from '../data/ServerListCache';
import type {SnapshotStorage} from '../../../shared/cache/SnapshotStorage';
import type {ServerSummary} from '../model/ServerModel';

class MemoryStorage implements SnapshotStorage {
  entries = new Map<string, unknown>();
  async get(key: string) {
    return this.entries.get(key);
  }
  async put(key: string, value: unknown) {
    this.entries.set(key, value);
  }
  async remove(key: string) {
    this.entries.delete(key);
  }
}
const servers = Array.from({length: 170}, (_, i): ServerSummary => ({
  id: String(i),
  name: 'Server ' + i,
  label: 'S',
  color: '#123456',
  ownerUsername: 'me',
}));
const flush = async () => {
  for (let i = 0; i < 12; i++) await Promise.resolve();
};

it('starts at thirty, grows to seventy, slides twenty, and persists at most one hundred minimal rows', async () => {
  const storage = new MemoryStorage();
  const confirmed = jest.fn();
  const access = new ServerListCache(storage).forAccount('Me', confirmed);
  const directory = access.directory(async () =>
    servers.map(server => ({
      ...server,
      photo: 'private',
      myPermissions: ['administrator'],
    })),
  );
  await directory.refresh();
  expect(directory.window.value.items).toHaveLength(30);
  await directory.move('forward');
  expect(directory.window.value.items).toHaveLength(50);
  await directory.move('forward');
  expect(directory.window.value.items).toHaveLength(70);
  const retained = directory.window.value.items[20];
  await directory.move('forward');
  expect(directory.window.value.offset).toBe(20);
  expect(directory.window.value.items[0]).toBe(retained);
  await flush();
  const snapshot = storage.entries.get('me') as {items: ServerSummary[]};
  expect(snapshot.items).toHaveLength(100);
  expect(JSON.stringify(snapshot)).not.toContain('private');
  expect(JSON.stringify(snapshot)).not.toContain('administrator');
  expect(confirmed).toHaveBeenLastCalledWith(
    new Set(servers.map(server => server.id)),
  );
  expect(directory.confirmedIds.value?.has('169')).toBe(true);
});

it('shares the warm resource only within one normalized account and restores disk before a stalled network', async () => {
  const storage = new MemoryStorage();
  const owner = new ServerListCache(storage);
  const directory = owner
    .forAccount('Me', () => {})
    .directory(async () => servers);
  await directory.refresh();
  await flush();
  expect(owner.forAccount('me', () => {}).directory(async () => servers)).toBe(
    directory,
  );
  const other = owner.forAccount('other', () => {}).directory(async () => []);
  expect(other.window.value.items).toEqual([]);
  const restarted = new ServerListCache(storage)
    .forAccount('me', () => {})
    .directory(() => new Promise(() => {}));
  void restarted.refresh();
  await flush();
  expect(restarted.window.value.items.map(server => server.id)).toEqual(
    servers.slice(0, 30).map(server => server.id),
  );
});

it('does not wait for asynchronous invalidation and preserves cache on a technical error', async () => {
  const storage = new MemoryStorage();
  const owner = new ServerListCache(storage);
  let invalidating = false;
  const access = owner.forAccount('me', () => {
    invalidating = true;
  });
  const directory = access.directory(async () => servers);
  await directory.refresh();
  expect(invalidating).toBe(true);
  await flush();
  access.directory(async () => {
    throw new Error('offline');
  });
  await expect(directory.refresh()).rejects.toThrow('offline');
  expect(directory.window.value.items).toHaveLength(30);
  await flush();
  await access.remove('0');
  expect(directory.window.value.items.some(server => server.id === '0')).toBe(
    false,
  );
  expect(
    (storage.entries.get('me') as {items: ServerSummary[]}).items.some(
      server => server.id === '0',
    ),
  ).toBe(false);
});
