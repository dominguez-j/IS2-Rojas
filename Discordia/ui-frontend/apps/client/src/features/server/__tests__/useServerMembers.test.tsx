import {ServerMemberDirectory} from '../../../shared/cache/ServerMemberDirectory';
import {act, renderHook, waitFor} from '@testing-library/react-native';
import {useServerMembers} from '../viewmodel/useServerMembers';
import type {ServerRepository} from '../model/ServerRepository';
import type {ServerMember} from '../model/ServerModel';
import {
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return {promise, resolve, reject};
}
const ana: ServerMember = {
  id: 'cached-ana',
  username: 'ana',
  name: 'Ana local',
  initials: 'A',
  color: '#123456',
  state: 'online',
  photo: 'local:tn',
};

it('muestra la lista local antes de la red y conserva el perfil/identidad al reconciliar la pertenencia', async () => {
  const remote = deferred<ServerMember[]>();
  const repository = {
    getCachedServerMembers: jest
      .fn()
      .mockResolvedValue([ana, {...ana, id: 'removed', username: 'removed'}]),
    listServerMembers: jest.fn(() => remote.promise),
  } as unknown as ServerRepository;
  const {result} = await renderHook(() => useServerMembers(repository, 's1'));
  await waitFor(() => expect(result.current.members).toHaveLength(2));
  expect(result.current.isLoading).toBe(false);
  await act(async () =>
    remote.resolve([
      {
        ...ana,
        id: 'remote-id',
        name: 'ana',
        photo: null,
        profileStatus: 'loading',
        roles: ['Admin'],
      },
      {...ana, id: 'new', username: 'new', profileStatus: 'loading'},
    ]),
  );
  expect(result.current.members).toEqual([
    expect.objectContaining({
      id: 'cached-ana',
      name: 'Ana local',
      photo: 'local:tn',
      roles: ['Admin'],
    }),
    expect.objectContaining({username: 'new', profileStatus: 'loading'}),
  ]);
});

it.each([new ServerAccessDeniedError(), new ServerNotFoundError()])(
  'retira la lista ante denegación de acceso: %s',
  async error => {
    const remote = deferred<ServerMember[]>();
    const repository = {
      getCachedServerMembers: async () => [ana],
      listServerMembers: () => remote.promise,
    } as unknown as ServerRepository;
    const {result} = await renderHook(() => useServerMembers(repository, 's1'));
    await waitFor(() => expect(result.current.members).toEqual([ana]));
    await act(async () => remote.reject(error));
    expect(result.current.members).toEqual([]);
    expect(result.current.error).toBe(error);
  },
);

it('conserva filas cacheadas ante un fallo técnico', async () => {
  const repository = {
    getCachedServerMembers: async () => [ana],
    listServerMembers: async () => {
      throw new Error('offline');
    },
  } as unknown as ServerRepository;
  const {result} = await renderHook(() => useServerMembers(repository, 's1'));
  await waitFor(() => expect(result.current.error).toBeInstanceOf(Error));
  expect(result.current.members).toEqual([ana]);
  expect(result.current.isLoading).toBe(false);
});

it('descarta respuestas tardías del servidor anterior y soporta repositorios sin caché', async () => {
  const old = deferred<ServerMember[]>();
  const repository = {
    listServerMembers: (id: string) =>
      id === 's1' ? old.promise : Promise.resolve([{...ana, username: 'bea'}]),
  } as unknown as ServerRepository;
  const {result, rerender} = await renderHook(
    ({id}: {id: string}) => useServerMembers(repository, id),
    {initialProps: {id: 's1'}},
  );
  await rerender({id: 's2'});
  await waitFor(() => expect(result.current.members[0]?.username).toBe('bea'));
  await act(async () => old.resolve([ana]));
  expect(result.current.members[0]?.username).toBe('bea');
});

it('no reutiliza miembros en memoria de otra cuenta aunque el servidor coincida', async () => {
  const old = deferred<ServerMember[]>();
  const first = {
    getCachedServerMembers: async () => [ana],
    listServerMembers: () => old.promise,
  } as unknown as ServerRepository;
  const next = deferred<ServerMember[]>();
  const second = {
    listServerMembers: () => next.promise,
  } as unknown as ServerRepository;
  const {result, rerender} = await renderHook(
    ({repository}: {repository: ServerRepository}) =>
      useServerMembers(repository, 's1'),
    {initialProps: {repository: first}},
  );
  await waitFor(() => expect(result.current.members).toEqual([ana]));
  await rerender({repository: second});
  expect(result.current.members).toEqual([]);
  await act(async () => old.resolve([ana]));
  expect(result.current.members).toEqual([]);
  await act(async () => next.resolve([{...ana, username: 'bea'}]));
  expect(result.current.members[0]?.username).toBe('bea');
});

it('uses the same warm membership resource immediately and pages without a full React list', async () => {
  const all = Array.from({length: 95}, (_, i) => ({
    username: 'user-' + i,
    roles: [],
  }));
  const remote = deferred<typeof all>();
  const directory = new ServerMemberDirectory('me', {
    read: async () => ({items: all, offset: 0, total: all.length}),
    load: () => remote.promise,
    save: async () => {},
    remove: async () => {},
    isAccessError: () => false,
  });
  const repository = {
    memberDirectory: () => directory,
  } as unknown as ServerRepository;
  const first = await renderHook(() => useServerMembers(repository, 's1'));
  await waitFor(() => expect(first.result.current.members).toHaveLength(30));
  await act(async () => remote.resolve(all));
  await act(async () => first.result.current.loadMemberWindow?.('forward'));
  expect(first.result.current.members).toHaveLength(50);
  await first.unmount();
  const second = await renderHook(() => useServerMembers(repository, 's1'));
  expect(second.result.current.members).toHaveLength(50);
  expect(second.result.current.memberWindow).toBe(directory.window.value);
  await act(async () => second.result.current.loadMemberWindow?.('forward'));
  expect(second.result.current.members).toHaveLength(50);
  expect(second.result.current.memberWindow?.offset).toBe(20);
});
