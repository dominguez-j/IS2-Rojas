import {act, renderHook, waitFor} from '@testing-library/react-native';
import {ApiError} from '@discordia/api-client';
import {useAuth} from '@discordia/auth';
import {MockAccountPushService} from '../data/MockAccountPushService';
import {useAccountPushRegistration} from '../viewmodel/useAccountPushRegistration';
import {
  subscribeToDestinationChanges,
  useAccountPushDestination,
  type ReadPushDestination,
} from '../data/accountPushDestination';

jest.mock('@discordia/auth', () => ({useAuth: jest.fn()}));
jest.mock('../data/accountPushDestination', () => ({
  useAccountPushDestination: jest.fn(),
  subscribeToDestinationChanges: jest.fn(() => () => {}),
}));

function setup() {
  const unsubscribe = jest.fn();
  const onSessionRefreshed = jest.fn((_listener: () => void) => unsubscribe);
  const apiClient = {onSessionRefreshed} as unknown as ReturnType<
    typeof useAuth
  >['apiClient'];
  const setAccount = (username: string, enabled = true) => {
    jest.mocked(useAuth).mockReturnValue({
      apiClient,
      username,
      status: 'authenticated',
      deviceAccounts: enabled
        ? {availability: 'ready', accounts: [], accountLimit: 5}
        : undefined,
    } as ReturnType<typeof useAuth>);
  };
  setAccount('a');
  const mock = new MockAccountPushService();
  const factory: NonNullable<
    Parameters<typeof useAccountPushRegistration>[0]
  > = (_api, username) => mock.forAccount(username);
  const read = jest
    .fn<ReturnType<ReadPushDestination>, Parameters<ReadPushDestination>>()
    .mockResolvedValue({id: 'one', platform: 'android', token: 'token'});
  jest.mocked(useAccountPushDestination).mockReturnValue(read);
  return {setAccount, read, unsubscribe, onSessionRefreshed, factory};
}

test('conserva la pausa por cuenta y descarta una acción de la sesión anterior', async () => {
  const {setAccount, unsubscribe, factory} = setup();
  const {result, rerender} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  await waitFor(() => expect(result.current?.paused).toBe(false));
  const old = result.current;
  await act(() => old!.setPaused(true));
  expect(result.current?.paused).toBe(true);
  setAccount('b');
  await rerender({});
  await waitFor(() => expect(result.current?.paused).toBe(false));
  await act(() => old!.setPaused(false));
  expect(result.current?.paused).toBe(false);
  expect(unsubscribe).toHaveBeenCalled();
  setAccount('a');
  await rerender({});
  await waitFor(() => expect(result.current?.paused).toBe(true));
});

test('no registra instalaciones legadas ni crea una asociación si no se habilitó la simulación', async () => {
  const {setAccount, read, factory: mockFactory} = setup();
  let factory: typeof mockFactory | null = null;
  const {result, rerender} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  expect(result.current).toBeNull();
  factory = mockFactory;
  setAccount('a', false);
  await rerender({});
  expect(result.current).toBeNull();
  expect(read).not.toHaveBeenCalled();
});

test('pide permiso con una acción explícita y responde a cambios de destino', async () => {
  const {read, factory} = setup();
  read.mockResolvedValueOnce('prompt').mockResolvedValueOnce({
    id: 'two',
    platform: 'android',
    token: 'token-two',
  });
  const {result} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  await waitFor(() =>
    expect(result.current?.registration.status).toBe('prompt'),
  );
  expect(read.mock.calls[0]?.[1]).toBe(false);
  await act(() => result.current!.registration.enable());
  expect(read.mock.calls[1]?.[1]).toBe(true);
  expect(result.current?.registration.status).toBe('enabled');
  read.mockResolvedValue({id: 'two', platform: 'android', token: 'rotated'});
  const listeners = jest.mocked(subscribeToDestinationChanges).mock.calls;
  await act(async () => listeners.at(-1)?.[0]());
  expect(read.mock.calls[2]?.[1]).toBe(false);
  expect(result.current?.registration.status).toBe('enabled');
});

test('respeta el cierre del aviso, sincroniza al refrescar y recupera errores transitorios', async () => {
  const {read, onSessionRefreshed, factory} = setup();
  read.mockResolvedValue('prompt');
  const {result} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  await waitFor(() =>
    expect(result.current?.registration.status).toBe('prompt'),
  );
  await act(() => result.current!.registration.dismiss());
  const refresh = onSessionRefreshed.mock.calls[0]![0];
  await act(async () => refresh());
  expect(result.current?.registration.status).toBe('dismissed');
  read.mockRejectedValueOnce(new Error('No se pudo leer el destino'));
  await act(async () => refresh());
  // Un fallo en segundo plano no vuelve a abrir el aviso cerrado.
  expect(result.current?.registration.status).toBe('dismissed');
  read.mockRejectedValueOnce(new Error('No se pudo leer el destino'));
  await act(() => result.current!.registration.enable());
  expect(result.current?.registration.status).toBe('error');
  read.mockResolvedValue({
    id: 'recovered',
    platform: 'android',
    token: 'token-recovered',
  });
  await act(() => result.current!.registration.enable());
  expect(result.current?.registration.status).toBe('enabled');
});

test('un cambio físico que llega durante el alta provoca otra lectura al terminar', async () => {
  const {read, factory} = setup();
  let finish:
    | ((destination: Awaited<ReturnType<ReadPushDestination>>) => void)
    | undefined;
  read
    .mockImplementationOnce(
      () =>
        new Promise(resolve => {
          finish = resolve;
        }),
    )
    .mockResolvedValue({
      id: 'waiting',
      platform: 'android',
      token: 'new-token',
    });
  const {result} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  const listeners = jest.mocked(subscribeToDestinationChanges).mock.calls;
  await act(async () => listeners.at(-1)?.[0]());
  expect(read).toHaveBeenCalledTimes(1);
  await act(async () =>
    finish?.({id: 'waiting', platform: 'android', token: 'old-token'}),
  );
  await waitFor(() => expect(read).toHaveBeenCalledTimes(2));
  expect(result.current?.registration.status).toBe('enabled');
});

test('ante un 409 reemplaza el destino una sola vez y queda activo', async () => {
  const {read, factory} = setup();
  const ensureDestination = jest
    .fn()
    .mockRejectedValueOnce(new ApiError(409, undefined));
  const conflicting: typeof factory = (api, username) => {
    const repository = factory(api, username);
    const original = repository.ensureDestination.bind(repository);
    ensureDestination.mockImplementation(original);
    return {
      ...repository,
      read: repository.read.bind(repository),
      renew: repository.renew.bind(repository),
      setPaused: repository.setPaused.bind(repository),
      ensureDestination,
    };
  };
  read
    .mockResolvedValueOnce({id: 'old', platform: 'android', token: 'stale'})
    .mockResolvedValueOnce({id: 'new', platform: 'android', token: 'fresh'});

  const {result} = await renderHook(() =>
    useAccountPushRegistration(conflicting, true),
  );

  await waitFor(() =>
    expect(result.current?.registration.status).toBe('enabled'),
  );
  expect(read).toHaveBeenCalledTimes(2);
  expect(read.mock.calls[1]?.slice(1)).toEqual([false, true]);
  expect(ensureDestination).toHaveBeenCalledTimes(2);
  expect(ensureDestination.mock.calls[1]?.[0]).toEqual({
    id: 'new',
    platform: 'android',
    token: 'fresh',
  });
});

test('otros errores del registro no reemplazan el destino', async () => {
  const {read, factory} = setup();
  const failing: typeof factory = (api, username) => {
    const repository = factory(api, username);
    return {
      read: repository.read.bind(repository),
      renew: repository.renew.bind(repository),
      setPaused: repository.setPaused.bind(repository),
      ensureDestination: jest
        .fn()
        .mockRejectedValue(new ApiError(503, undefined)),
    };
  };

  const {result} = await renderHook(() =>
    useAccountPushRegistration(failing, true),
  );

  await waitFor(() =>
    expect(result.current?.registration.status).toBe('dismissed'),
  );
  expect(read).toHaveBeenCalledTimes(1);
  expect(read.mock.calls[0]?.[2]).toBeUndefined();
  await act(() => result.current!.registration.enable());
  expect(result.current?.registration.status).toBe('error');
  expect(read).toHaveBeenCalledTimes(2);
  expect(read.mock.calls[1]?.[2]).toBeUndefined();
});

test('un fallo al abrir la app con el permiso concedido no abre el aviso', async () => {
  const {read, onSessionRefreshed, factory} = setup();
  read.mockRejectedValue(new Error('SERVICE_NOT_AVAILABLE'));
  const {result} = await renderHook(() =>
    useAccountPushRegistration(factory, true),
  );
  await waitFor(() =>
    expect(result.current?.registration.status).toBe('dismissed'),
  );
  await act(async () => onSessionRefreshed.mock.calls[0]![0]());
  const listeners = jest.mocked(subscribeToDestinationChanges).mock.calls;
  await act(async () => listeners.at(-1)?.[0]());
  expect(result.current?.registration.status).toBe('dismissed');
});
