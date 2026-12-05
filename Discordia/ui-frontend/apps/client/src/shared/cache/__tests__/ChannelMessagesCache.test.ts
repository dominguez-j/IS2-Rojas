import {
  ChannelMessagesCache,
  type CachedChannelMessage,
  type ChannelMessagesSnapshot,
  type ChannelMessagesStorage,
} from '../ChannelMessagesCache';

class MemoryStorage implements ChannelMessagesStorage {
  entries = new Map<string, unknown>();
  async list() {
    return [...this.entries.values()];
  }
  async get(key: string) {
    return this.entries.get(key);
  }
  async put(key: string, snapshot: ChannelMessagesSnapshot) {
    this.entries.set(key, snapshot);
  }
  async remove(key: string) {
    this.entries.delete(key);
  }
}
const message = (seq: number): CachedChannelMessage => ({
  id: 'm-' + seq,
  seq,
  author: 'ana',
  content: 'Texto ' + seq,
  createdAt: '2026-01-01T00:00:00Z',
  editedAt: null,
});
const page = (from: number, to: number, nextBefore: number | null = from) => ({
  items: Array.from({length: to - from + 1}, (_, i) => message(from + i)),
  nextBefore,
  nextAfter: to,
});

it('persiste hasta doscientos mensajes por cuenta y canal sin mezclar cuentas', async () => {
  const storage = new MemoryStorage();
  const cache = new ChannelMessagesCache(storage);
  await cache.forAccount('Mateo').replace('c1', page(1, 200, null));
  await cache.forAccount('mateo').upsert('c1', message(201));
  const restored = new ChannelMessagesCache(storage).forAccount('mateo');
  const result = await restored.get('c1');
  expect(result?.items).toHaveLength(200);
  expect(result?.items[0]?.seq).toBe(2);
  expect(result?.items.at(-1)?.seq).toBe(201);
  expect(result?.nextBefore).toBe(2);
  expect(await cache.forAccount('otra').get('c1')).toBeNull();
  expect(await cache.forAccount('mateo').get('c2')).toBeNull();
});

it('leer páginas viejas no expulsa mensajes recientes, ni duplica ids', async () => {
  const access = new ChannelMessagesCache(new MemoryStorage()).forAccount(
    'mateo',
  );
  await access.replace('c1', page(51, 100));
  await access.mergeOlder('c1', page(1, 51, null));
  expect((await access.get('c1'))?.items).toHaveLength(100);
  await access.upsert('c1', message(101));
  await access.mergeOlder('c1', page(1, 10, null));
  expect((await access.get('c1'))?.items.map(item => item.seq)).toEqual(
    Array.from({length: 101}, (_, i) => i + 1),
  );
});

it('la respuesta autoritativa elimina datos cacheados y conserva ediciones y bajas confirmadas', async () => {
  const access = new ChannelMessagesCache(new MemoryStorage()).forAccount(
    'mateo',
  );
  await access.replace('c1', page(1, 10));
  await access.edit('c1', 'm-2', 'Editado');
  await access.deleteMessage('c1', 'm-3', 11);
  let cached = await access.get('c1');
  expect(cached?.items.find(item => item.id === 'm-2')?.content).toBe(
    'Editado',
  );
  expect(cached?.items.find(item => item.id === 'm-3')).toBeUndefined();
  expect(cached?.nextAfter).toBe(11);
  await access.replace('c1', page(8, 10, null));
  cached = await access.get('c1');
  expect(cached?.items.map(item => item.seq)).toEqual([8, 9, 10]);
  await access.replace('c1', {items: [], nextBefore: null, nextAfter: null});
  expect((await access.get('c1'))?.items).toEqual([]);
  await access.remove('c1');
  expect(await access.get('c1')).toBeNull();
});

it('valida almacenamiento y descarta datos ajenos al canal, fotos y campos no contractuales', async () => {
  const storage = new MemoryStorage();
  const cache = new ChannelMessagesCache(storage);
  storage.entries.set(JSON.stringify(['mateo', 'c1']), {items: 'corrupt'});
  const access = cache.forAccount('mateo');
  expect(await access.get('c1')).toBeNull();
  await access.replace('c1', {
    items: [
      {
        ...message(1),
        authorPhoto: 'sensitive-url',
        pending: true,
      } as CachedChannelMessage,
      {...message(2), channelId: 'other'},
    ],
    nextBefore: null,
    nextAfter: 2,
  });
  expect((await access.get('c1'))?.items.map(item => item.seq)).toEqual([1]);
  expect(JSON.stringify([...storage.entries.values()])).not.toContain(
    'sensitive-url',
  );
});

it('una falla de escritura no bloquea operaciones posteriores', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  jest.spyOn(storage, 'put').mockRejectedValueOnce(new Error('quota'));
  await expect(access.replace('c1', page(1, 1))).rejects.toThrow('quota');
  await access.replace('c1', page(1, 2));
  expect((await access.get('c1'))?.items).toHaveLength(2);
});

it('expone cincuenta iniciales sin esperar la escritura y conserva hasta doscientos en disco', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('Mateo');
  const save = access.replace('c1', page(1, 100));
  expect(access.peek('c1')?.items.map(item => item.seq)).toEqual(
    Array.from({length: 50}, (_, i) => i + 51),
  );
  expect(access.peek('c1')?.nextBefore).toBe(51);
  await save;
  expect((await access.get('c1'))?.items).toHaveLength(100);
  expect(access.peek('c1')?.items).toHaveLength(50);
  await access.upsert('c1', message(101));
  expect(access.peek('c1')?.items[0]?.seq).toBe(51);
});

it('la memoria se aísla por cuenta y canal y una instancia nueva arranca vacía', async () => {
  const storage = new MemoryStorage();
  const cache = new ChannelMessagesCache(storage);
  await cache.forAccount('Mateo').replace('c1', page(1, 100));
  expect(cache.forAccount('mateo').peek('c1')?.items).toHaveLength(50);
  expect(cache.forAccount('otra').peek('c1')).toBeNull();
  expect(cache.forAccount('mateo').peek('c2')).toBeNull();
  const restored = new ChannelMessagesCache(storage).forAccount('mateo');
  expect(restored.peek('c1')).toBeNull();
  await restored.get('c1');
  expect(restored.peek('c1')?.items).toHaveLength(50);
});

it('ediciones y bajas actualizan RAM inmediatamente aunque falle el almacenamiento', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  await access.replace('c1', page(1, 100));
  jest.spyOn(storage, 'put').mockRejectedValue(new Error('offline'));
  const editing = access.edit('c1', 'm-100', 'Editado en RAM');
  expect(access.peek('c1')?.items.at(-1)?.content).toBe('Editado en RAM');
  await expect(editing).rejects.toThrow('offline');
  await access.get('c1');
  expect(access.peek('c1')?.items.at(-1)?.content).toBe('Editado en RAM');
  const deleting = access.deleteMessage('c1', 'm-100');
  expect(access.peek('c1')?.items.some(item => item.id === 'm-100')).toBe(
    false,
  );
  await expect(deleting).rejects.toThrow('offline');
});

it('una lectura de disco anterior no restaura la memoria después de invalidarla', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  await access.replace('c1', page(1, 100));
  const saved = await storage.get(JSON.stringify(['mateo', 'c1']));
  let resolve!: (value: unknown) => void;
  jest.spyOn(storage, 'get').mockReturnValueOnce(
    new Promise(done => {
      resolve = done;
    }),
  );
  const reading = access.get('c1');
  await Promise.resolve();
  const removing = access.remove('c1');
  expect(access.peek('c1')).toBeNull();
  resolve(saved);
  await reading;
  expect(access.peek('c1')).toBeNull();
  await removing;
});

it('peek no hace I/O ni permite modificar los mensajes de la memoria desde afuera', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  await access.replace('c1', page(1, 100));
  const read = jest.spyOn(storage, 'get');
  const snapshot = access.peek('c1')!;
  snapshot.items[0]!.content = 'Modificación externa';
  snapshot.items.pop();
  expect(access.peek('c1')?.items).toHaveLength(50);
  expect(access.peek('c1')?.items[0]?.content).toBe('Texto 51');
  expect(read).not.toHaveBeenCalled();
});

it('una escritura posterior no pierde una edición confirmada que solo pudo guardarse en RAM', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  await access.replace('c1', page(1, 100));
  jest.spyOn(storage, 'put').mockRejectedValueOnce(new Error('quota'));
  await expect(access.edit('c1', 'm-100', 'Editado')).rejects.toThrow('quota');
  await access.upsert('c1', message(101));
  expect(
    access.peek('c1')?.items.find(item => item.id === 'm-100')?.content,
  ).toBe('Editado');
  expect(
    (await access.get('c1'))?.items.find(item => item.id === 'm-100')?.content,
  ).toBe('Editado');
});

it('actualizar una página reciente conserva la historia fuera de ese rango sin resucitar bajas en el rango actualizado', async () => {
  const access = new ChannelMessagesCache(new MemoryStorage()).forAccount(
    'mateo',
  );
  await access.replace('c1', page(1, 200, null));
  const fresh = page(151, 200);
  fresh.items = fresh.items.filter(message => message.id !== 'm-190');
  await access.replace('c1', fresh);
  const cached = await access.get('c1');
  expect(cached?.items[0]?.seq).toBe(1);
  expect(cached?.items).toHaveLength(199);
  expect(cached?.items.some(message => message.id === 'm-190')).toBe(false);
});

it('removes revoked server histories, blocks late writes, and keeps other accounts and mapped servers', async () => {
  const storage = new MemoryStorage();
  const owner = new ChannelMessagesCache(storage);
  const access = owner.forAccount('me');
  access.associateServer!('gone', ['c1']);
  access.associateServer!('kept', ['c2']);
  await access.replace('c1', page(1, 10));
  await access.replace('c2', page(1, 10));
  await owner.forAccount('other').replace('c1', page(1, 10));
  const clear = jest.fn();
  access.bindView!('c1', {read: () => page(1, 10), apply: () => {}, clear});
  const removal = access.removeMissingServers!(new Set(['kept']));
  expect(clear).toHaveBeenCalled();
  expect(access.peek('c1')).toBeNull();
  await removal;
  await access.upsert('c1', message(20));
  expect(await access.get('c1')).toBeNull();
  expect(await access.get('c2')).not.toBeNull();
  expect(await owner.forAccount('other').get('c1')).not.toBeNull();
  expect(storage.entries.has(JSON.stringify(['me', 'c1']))).toBe(false);
});

it('cleans persisted histories after restart and conservatively removes unassociated older snapshots', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('me');
  access.associateServer!('gone', ['c1']);
  access.associateServer!('kept', ['c2']);
  await access.replace('c1', page(1, 3));
  await access.replace('c2', page(1, 3));
  await access.replace('legacy', page(1, 3));
  const restarted = new ChannelMessagesCache(storage).forAccount('me');
  await restarted.removeMissingServers!(new Set(['kept']), true);
  expect(await restarted.get('c1')).toBeNull();
  expect(await restarted.get('legacy')).toBeNull();
  expect(await restarted.get('c2')).not.toBeNull();
});

it('conserva las menciones al guardar y restaurar el caché', async () => {
  const storage = new MemoryStorage();
  const access = new ChannelMessagesCache(storage).forAccount('mateo');
  await access.upsert('c1', {
    ...message(1),
    mentions: [{kind: 'user', target: 'mateo'}],
  });

  const restored = await new ChannelMessagesCache(storage)
    .forAccount('mateo')
    .get('c1');

  expect(restored?.items[0]?.mentions).toEqual([
    {kind: 'user', target: 'mateo'},
  ]);
});
