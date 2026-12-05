import {
  OrderedListResource,
  type OrderedListSource,
} from '../OrderedListResource';
import {MEMBER_CACHE_LIMITS} from '../memberCacheLimits';

const rows = Array.from({length: 125}, (_, i) => ({id: String(i)}));
function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason: unknown) => void;
  const promise = new Promise<T>((yes, no) => {
    resolve = yes;
    reject = no;
  });
  return {promise, resolve, reject};
}
const flush = async () => {
  for (let i = 0; i < 10; i++) await Promise.resolve();
};
function create(overrides: Partial<OrderedListSource<{id: string}>> = {}) {
  const source = {
    read: jest.fn().mockResolvedValue(null),
    load: jest.fn().mockResolvedValue(rows),
    save: jest.fn().mockResolvedValue(undefined),
    remove: jest.fn().mockResolvedValue(undefined),
    isAccessError: (error: unknown) => error === 'forbidden',
    ...overrides,
  };
  return {
    source,
    resource: new OrderedListResource(
      MEMBER_CACHE_LIMITS,
      source,
      row => row.id,
      (a, b) => a.id === b.id,
    ),
  };
}

it('starts with thirty, grows to fifty and slides twenty in both directions preserving identities', async () => {
  const {resource} = create();
  await resource.refresh();
  expect(resource.window.value.items).toHaveLength(30);
  const retained = resource.window.value.items[20];
  await resource.move('forward');
  expect(resource.window.value.items).toHaveLength(50);
  await resource.move('forward');
  expect(resource.window.value.offset).toBe(20);
  expect(resource.window.value.items[0]).toBe(retained);
  await resource.move('backward');
  expect(resource.window.value.offset).toBe(0);
  expect(resource.window.value.items).toHaveLength(50);
});

it('fetches remotely even when disk stalls, ignores late disk and preserves the warm window', async () => {
  const disk = deferred<null>();
  const {source, resource} = create({read: () => disk.promise});
  await resource.refresh();
  expect(source.load).toHaveBeenCalledTimes(1);
  const first = resource.window.value.items[0];
  disk.resolve(null);
  await flush();
  expect(resource.window.value.items[0]).toBe(first);
  const network = deferred<{id: string}[]>();
  jest.spyOn(source, 'load').mockImplementation(() => network.promise);
  const refresh = resource.refresh();
  expect(resource.window.value.items[0]).toBe(first);
  network.resolve(rows);
  await refresh;
});

it('publishes cached rows while remote waits and never resurrects them after revocation', async () => {
  const remote = deferred<{id: string}[]>();
  const {resource} = create({
    read: async () => ({items: rows, offset: 0, total: rows.length}),
    load: () => remote.promise,
  });
  const refresh = resource.refresh();
  await flush();
  expect(resource.window.value.items).toHaveLength(30);
  remote.reject('forbidden');
  await expect(refresh).rejects.toBe('forbidden');
  expect(resource.window.value.items).toEqual([]);
});

it('retains a late disk fallback on technical failure and ignores stale network after invalidation', async () => {
  const disk = deferred<{
    items: {id: string}[];
    offset: number;
    total: number;
  }>();
  const {resource} = create({
    read: () => disk.promise,
    load: async () => {
      throw new Error('offline');
    },
  });
  await expect(resource.refresh()).rejects.toThrow('offline');
  disk.resolve({items: rows, offset: 0, total: rows.length});
  await flush();
  expect(resource.window.value.items).toHaveLength(30);
  expect(resource.waiting.value).toBe(false);

  const remote = deferred<{id: string}[]>();
  const next = create({load: () => remote.promise});
  const refresh = next.resource.refresh();
  await next.resource.invalidate();
  remote.resolve(rows);
  await refresh;
  await flush();
  expect(next.resource.window.value.items).toEqual([]);
  expect(next.source.save).not.toHaveBeenCalled();
});

it('handles an empty authoritative list and persistence failures without hiding the remote data', async () => {
  const {resource} = create({
    load: async () => [],
    read: async () => ({items: rows, offset: 0, total: rows.length}),
  });
  await resource.refresh();
  expect(resource.window.value.items).toEqual([]);
  expect(resource.window.value.total).toBe(0);
  const next = create({
    save: async () => {
      throw new Error('quota');
    },
  });
  await next.resource.refresh();
  await flush();
  expect(next.resource.window.value.items).toHaveLength(30);
});

it('fills the window from the new end when the authoritative list shrinks', async () => {
  let current = rows;
  const {resource} = create({load: async () => current});
  await resource.refresh();
  await resource.move('forward');
  await resource.move('forward');
  expect(resource.window.value.offset).toBe(20);
  current = rows.slice(0, 12);
  await resource.refresh();
  expect(resource.window.value.offset).toBe(0);
  expect(resource.window.value.items).toHaveLength(12);
});
