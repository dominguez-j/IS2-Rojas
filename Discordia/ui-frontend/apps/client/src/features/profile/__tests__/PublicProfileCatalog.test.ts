import {effect} from '@preact/signals-react';

import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {PublicProfileCatalog} from '../data/PublicProfileCatalog';

const summary = (alias: string): CachedPublicProfile => ({
  username: 'ana',
  profileId: 'profile-ana',
  alias,
  description: '',
  state: 'online',
  statusText: '',
  createdAt: '2024-01-01T00:00:00.000Z',
  fallbackColor: '#123456',
  avatarUploadId: 'upload-1',
  avatarCrop: null,
  thumbnailUri: `memory:${alias}`,
});

it('publica la caché antes que la respuesta remota', async () => {
  const loadCached = jest.fn().mockResolvedValue(summary('local'));
  const loadRemote = jest.fn().mockResolvedValue(summary('remota'));
  const catalog = new PublicProfileCatalog(loadCached, loadRemote);
  const values: string[] = [];
  const stop = effect(() => {
    const value = catalog.forUser('ana').store.value.value;
    if (value) values.push(value.alias);
  });

  await catalog.refresh('ANA');

  expect(values).toEqual(['local', 'remota']);
  expect(loadCached).toHaveBeenCalledWith('ana');
  expect(loadRemote).toHaveBeenCalledWith('ana');
  stop();
});

it('conserva el resumen local y marca el error si falla la consulta remota', async () => {
  const catalog = new PublicProfileCatalog(
    jest.fn().mockResolvedValue(summary('local')),
    jest.fn().mockRejectedValue(new Error('sin red')),
  );
  const entry = catalog.forUser('ana');

  await expect(catalog.refresh('ana')).resolves.toEqual({
    status: 'error',
    error: expect.any(Error),
  });
  expect(entry.store.value.value?.alias).toBe('local');
  expect(entry.store.error.value).toBeInstanceOf(Error);
  expect(entry.store.isLoading.value).toBe(false);
});

it('refresca una sola vez por username aunque cambie el casing', async () => {
  const loadCached = jest.fn().mockResolvedValue(null);
  const loadRemote = jest.fn().mockImplementation(async (username: string) => ({
    ...summary('remota'),
    username,
  }));
  const catalog = new PublicProfileCatalog(loadCached, loadRemote);

  await catalog.refreshMany(['Ana', 'ANA', 'ana']);

  expect(loadRemote).toHaveBeenCalledTimes(1);
  expect(loadRemote).toHaveBeenCalledWith('ana');
});

it('descarta los stores al cerrar la sesión del provider', async () => {
  const catalog = new PublicProfileCatalog(
    jest.fn().mockResolvedValue(summary('local')),
    jest.fn().mockResolvedValue(summary('remota')),
  );
  const entry = catalog.forUser('ana');
  await catalog.refresh('ana');

  catalog.dispose();

  expect(await entry.refresh()).toEqual({status: 'cancelled'});
  expect(catalog.forUser('ana')).not.toBe(entry);
});

it('limita a cuatro las consultas remotas de un lote de perfiles', async () => {
  let active = 0;
  let maximum = 0;
  const catalog = new PublicProfileCatalog(
    async () => null,
    async username => {
      active += 1;
      maximum = Math.max(maximum, active);
      await new Promise(resolve => setTimeout(resolve, 1));
      active -= 1;
      return {...summary(username), username};
    },
  );
  await catalog.refreshMany(Array.from({length: 12}, (_, i) => 'user-' + i));
  expect(maximum).toBe(4);
  catalog.dispose();
});

it('publica ocho resultados juntos sin mostrar perfiles individuales a medida que terminan', async () => {
  const resolvers = new Map<string, (value: CachedPublicProfile) => void>();
  const catalog = new PublicProfileCatalog(
    async () => null,
    username => new Promise(resolve => resolvers.set(username, resolve)),
  );
  const names = Array.from({length: 9}, (_, i) => 'user-' + i);
  const visible: number[] = [];
  const stop = effect(() => {
    visible.push(
      names.filter(name => catalog.forUser(name).store.value.value).length,
    );
  });
  const refresh = catalog.refreshMany(names);
  const tick = () => new Promise(resolve => setTimeout(resolve, 0));
  await tick();
  expect(resolvers.size).toBe(4);
  for (let i = 0; i < 7; i++) {
    const name = names[i]!;
    resolvers.get(name)!({...summary(name), username: name});
    await tick();
    expect(visible.at(-1)).toBe(0);
  }
  resolvers.get(names[7]!)!({...summary('last'), username: names[7]!});
  await tick();
  expect(visible.at(-1)).toBe(8);
  expect(resolvers.has(names[8]!)).toBe(true);
  resolvers.get(names[8]!)!({...summary('ninth'), username: names[8]!});
  await refresh;
  expect([...new Set(visible)]).toEqual([0, 8, 9]);
  stop();
  catalog.dispose();
});

it('no aplica resultados tardíos después de cerrar sesión', async () => {
  let resolve!: (value: CachedPublicProfile) => void;
  const catalog = new PublicProfileCatalog(
    async () => null,
    () =>
      new Promise(done => {
        resolve = done;
      }),
  );
  const entry = catalog.forUser('ana');
  const request = catalog.refresh('ana');
  await new Promise(done => setTimeout(done, 0));
  catalog.dispose();
  resolve(summary('late'));
  await expect(request).resolves.toEqual({status: 'cancelled'});
  expect(entry.store.value.value).toBeNull();
});

it('no repite consultas de mensajes que ya fueron pedidas para los miembros', async () => {
  const loadRemote = jest
    .fn()
    .mockImplementation(async username => ({...summary(username), username}));
  const catalog = new PublicProfileCatalog(async () => null, loadRemote);
  await catalog.refreshMany(['Ana', 'bea']);
  await catalog.ensureMany(['ANA', 'bea', 'ex-miembro']);
  await catalog.ensureMany(['ana', 'ex-miembro']);
  expect(loadRemote.mock.calls.map(([username]) => username)).toEqual([
    'ana',
    'bea',
    'ex-miembro',
  ]);
  catalog.dispose();
});

it('comparte usuarios entre lotes simultáneos y conserva el máximo global de cuatro consultas', async () => {
  let active = 0;
  let maximum = 0;
  const loadRemote = jest.fn().mockImplementation(async username => {
    active += 1;
    maximum = Math.max(maximum, active);
    await new Promise(resolve => setTimeout(resolve, 1));
    active -= 1;
    return {...summary(username), username};
  });
  const catalog = new PublicProfileCatalog(async () => null, loadRemote);
  await Promise.all([
    catalog.refreshMany(['ana', 'bea', 'ceci', 'dan', 'eva']),
    catalog.ensureMany(['ANA', 'bea', 'fer', 'gabi']),
    catalog.refreshMany(['BEA', 'fer', 'hugo']),
  ]);
  expect(loadRemote).toHaveBeenCalledTimes(8);
  expect(maximum).toBe(4);
  catalog.dispose();
});
