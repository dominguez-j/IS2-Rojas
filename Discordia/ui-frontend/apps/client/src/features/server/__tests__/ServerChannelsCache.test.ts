import {waitFor} from '@testing-library/react-native';
import {ServerChannelsCache} from '../data/ServerChannelsCache';
import type {SnapshotStorage} from '../../../shared/cache/SnapshotStorage';
import type {ServerDetail} from '../model/ServerModel';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';

class MemoryStorage implements SnapshotStorage {
  entries = new Map<string, unknown>();
  async list() {
    return [...this.entries.values()];
  }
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
const detail = (count = 150): ServerDetail => ({
  id: 's1',
  name: 'Servidor',
  label: 'S1',
  color: '#123456',
  ownerUsername: 'mateo',
  myPermissions: [],
  categories: [
    {
      id: 'cat',
      title: 'General',
      index: 0,
      channels: Array.from({length: count}, (_, i) => ({
        id: 'c' + i,
        name: 'Canal ' + i,
        kind: 'text' as const,
        index: i,
      })),
    },
  ],
});

it('mantiene diez iniciales, hasta cien en disco y cuarenta en RAM al desplazar lotes de veinticinco', async () => {
  const storage = new MemoryStorage();
  const entry = new ServerChannelsCache(storage)
    .forAccount('mateo')
    .forServer('s1', async () => detail());
  await entry.refresh();
  expect(entry.window.value.items).toHaveLength(10);
  await waitFor(() => expect(storage.entries.size).toBe(1));
  expect(
    (storage.entries.values().next().value as {items: unknown[]}).items,
  ).toHaveLength(100);
  await entry.move('forward');
  expect(entry.window.value.items).toHaveLength(35);
  const row = entry.window.value.items.find(item => item.channel.id === 'c25');
  await entry.move('forward');
  expect(entry.window.value.offset).toBe(20);
  expect(entry.window.value.items).toHaveLength(40);
  expect(entry.window.value.items.find(item => item.channel.id === 'c25')).toBe(
    row,
  );
  await entry.move('forward');
  expect(entry.window.value.offset).toBe(45);
  expect(entry.window.value.items).toHaveLength(40);
  await entry.move('backward');
  expect(entry.window.value.offset).toBe(20);
  expect(entry.selected.value?.id).toBe('c0');
});

it('vista, selección y caché leen los objetos de una única fuente canónica', async () => {
  const cache = new ServerChannelsCache(new MemoryStorage()).forAccount(
    'mateo',
  );
  const load = async () => detail();
  const entry = cache.forServer('s1', load);
  await entry.refresh();
  expect(cache.forServer('s1', load)).toBe(entry);
  const first = entry.window.value.items[0]!.channel;
  expect(entry.detail.value?.categories[0]?.channels[0]).toBe(first);
  expect(entry.selected.value).toBe(first);
});

it('muestra disco en frío mientras el backend está pendiente y no deja que una lectura tardía gane', async () => {
  const storage = new MemoryStorage();
  const seed = new ServerChannelsCache(storage)
    .forAccount('mateo')
    .forServer('s1', async () => detail());
  await seed.refresh();
  await waitFor(() => expect(storage.entries.size).toBe(1));
  let resolve!: (value: ServerDetail) => void;
  const entry = new ServerChannelsCache(storage).forAccount('mateo').forServer(
    's1',
    () =>
      new Promise(done => {
        resolve = done;
      }),
  );
  const refresh = entry.refresh();
  await waitFor(() => expect(entry.window.value.items).toHaveLength(10));
  const changed = detail();
  changed.categories[0]!.channels[0]!.name = 'Nombre actual';
  resolve(changed);
  await refresh;
  expect(entry.detail.value?.categories[0]?.channels[0]?.name).toBe(
    'Nombre actual',
  );
});

it.each([new ServerAccessDeniedError(), new ServerNotFoundError()])(
  'invalida memoria y disco al revocarse el acceso: %s',
  async error => {
    const storage = new MemoryStorage();
    const cache = new ServerChannelsCache(storage).forAccount('mateo');
    const entry = cache.forServer('s1', async () => detail());
    await entry.refresh();
    cache.forServer('s1', async () => {
      throw error;
    });
    await expect(entry.refresh()).rejects.toBe(error);
    expect(entry.detail.value).toBeNull();
    expect(entry.window.value.items).toEqual([]);
    expect(entry.selected.value).toBeNull();
    expect(storage.entries.size).toBe(0);
  },
);

it('aísla cuentas y conserva la lista ante un fallo técnico', async () => {
  const cache = new ServerChannelsCache(new MemoryStorage());
  const access = cache.forAccount('Mateo');
  const entry = access.forServer('s1', async () => detail());
  await entry.refresh();
  expect(cache.forAccount('mateo').forServer('s1', async () => detail())).toBe(
    entry,
  );
  expect(
    cache.forAccount('otra').forServer('s1', async () => detail()).detail.value,
  ).toBeNull();
  access.forServer('s1', async () => {
    throw new Error('offline');
  });
  await expect(entry.refresh()).rejects.toThrow('offline');
  expect(entry.window.value.items).toHaveLength(10);
});

it('comparte el fetch completo mientras se recorren ventanas cacheadas', async () => {
  const storage = new MemoryStorage();
  const access = new ServerChannelsCache(storage).forAccount('mateo');
  const entry = access.forServer('s1', async () => detail());
  await entry.refresh();
  await waitFor(() => expect(storage.entries.size).toBe(1));
  let resolve!: (value: ServerDetail) => void;
  const load = jest.fn(
    () =>
      new Promise<ServerDetail>(done => {
        resolve = done;
      }),
  );
  access.forServer('s1', load);
  const first = entry.move('forward');
  await waitFor(() => expect(entry.window.value.items).toHaveLength(35));
  const second = entry.move('forward');
  await waitFor(() => expect(entry.window.value.offset).toBe(20));
  expect(load).toHaveBeenCalledTimes(1);
  resolve(detail());
  await Promise.all([first, second]);
  expect(entry.window.value.items).toHaveLength(40);
});

it('clears revoked channel windows immediately and removes cold snapshots for the same account', async () => {
  const storage = new MemoryStorage();
  const owner = new ServerChannelsCache(storage);
  const access = owner.forAccount('me');
  const directory = access.forServer('s1', async () => detail(3));
  await directory.refresh();
  await owner
    .forAccount('other')
    .forServer('s1', async () => detail(3))
    .refresh();
  const removal = access.removeMissing!(new Set());
  expect(directory.window.value.items).toEqual([]);
  expect(directory.selected.value).toBeNull();
  await removal;
  expect(await storage.get(JSON.stringify(['me', 's1']))).toBeUndefined();
  expect(
    await storage.get(JSON.stringify(['other', 's1'])),
  ).not.toBeUndefined();
});

it('selecciona un canal de un resultado de búsqueda fuera de la ventana visible', async () => {
  const entry = new ServerChannelsCache(new MemoryStorage())
    .forAccount('mateo')
    .forServer('s1', async () => detail());
  await entry.refresh();
  entry.select('c120');
  await waitFor(() => expect(entry.selected.value?.id).toBe('c120'));
  expect(entry.window.value.items).toHaveLength(10);
});
