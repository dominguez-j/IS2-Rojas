import {ApiClient} from '../src/ApiClient';
import type {DeviceSession} from '../src/ApiClient';

const tokenStore = {
  getAccessToken: () => 'legacy',
  getRefreshToken: jest.fn(),
  setTokens: jest.fn(),
  clear: jest.fn(),
};

const response = (status: number, body: unknown) =>
  ({
    ok: status === 200,
    status,
    text: async () => JSON.stringify(body),
  }) as Response;

it('never retries an old request with the selected account’s token', async () => {
  let resolveRefresh!: (token: string) => void;
  const old: DeviceSession = {
    accessToken: 'ana-token',
    refresh: () =>
      new Promise(resolve => {
        resolveRefresh = resolve;
      }),
  };
  let selected = old;
  const fetchFn = jest.fn().mockResolvedValueOnce(response(401, {}));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore,
    fetchFn,
    deviceSession: () => selected,
  });
  const request = client.request('/resource');
  const rejected = expect(request).rejects.toThrow('La sesión activa cambió');
  await Promise.resolve();
  await Promise.resolve();
  selected = {accessToken: 'bruno-token', refresh: jest.fn()};
  resolveRefresh('stale');
  await rejected;
  expect(fetchFn).toHaveBeenCalledTimes(1);
  expect(client.getAccessToken()).toBe('bruno-token');
});

it('shares a refresh only inside its account and retries with its renewed token', async () => {
  const session = {
    accessToken: 'first',
    refresh: jest.fn().mockResolvedValue('next'),
  };
  const fetchFn = jest
    .fn()
    .mockResolvedValueOnce(response(401, {}))
    .mockResolvedValueOnce(response(401, {}))
    .mockResolvedValue(response(200, {}));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore,
    fetchFn,
    deviceSession: () => session,
  });
  await Promise.all([client.request('/one'), client.request('/two')]);
  expect(session.refresh).toHaveBeenCalledTimes(1);
  expect(
    fetchFn.mock.calls.slice(2).map(([, init]) => init.headers.Authorization),
  ).toEqual(['Bearer next', 'Bearer next']);
  expect(tokenStore.setTokens).not.toHaveBeenCalled();
});

it('a repository for A cannot start requests or reconnect using the new account', async () => {
  let active = {
    accessToken: 'ana',
    refresh: jest.fn().mockResolvedValue('ana-refreshed'),
  };
  const fetchFn = jest.fn().mockResolvedValue(response(200, {}));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore,
    fetchFn,
    deviceSession: () => active,
  });
  const oldRepositoryClient = client.forCurrentDeviceSession();
  active = {
    accessToken: 'bruno',
    refresh: jest.fn().mockResolvedValue('bruno-refreshed'),
  };
  const current = client.forCurrentDeviceSession();
  expect(oldRepositoryClient.getAccessToken()).toBeNull();
  await expect(
    oldRepositoryClient.request('/old-handled-event', {method: 'POST'}),
  ).rejects.toMatchObject({name: 'AbortError'});
  await expect(oldRepositoryClient.refreshSession()).rejects.toThrow(
    'La sesión activa cambió',
  );
  expect(fetchFn).not.toHaveBeenCalled();
  await current.request('/current');
  expect(fetchFn.mock.calls[0][1].headers.Authorization).toBe('Bearer bruno');
});
