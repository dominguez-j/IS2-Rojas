import {renderHook} from '@testing-library/react-native';

import {useAccountPushDestination} from '../data/accountPushDestination.web';
import {
  discardWebPushSubscription,
  readWebPushTransport,
} from '../data/webPushRegistration.web';

jest.mock('@discordia/config', () => ({
  getApiBaseUrl: () => 'https://gateway.example',
  getEnvironment: () => 'production',
  getWebPushConfig: () => ({enabled: true, publicKey: 'public-key'}),
}));
jest.mock('../data/webPushRegistration.web', () => ({
  discardWebPushSubscription: jest.fn().mockResolvedValue(undefined),
  readWebPushTransport: jest.fn(),
  supportsWebPush: () => true,
}));

const KEY = 'discordia.account-push.production.https%3A%2F%2Fgateway.example';

function subscription(endpoint: string) {
  return {
    subscription: {toJSON: () => ({endpoint})},
    createdSubscription: false,
  } as unknown as Awaited<ReturnType<typeof readWebPushTransport>>;
}

const originals = {
  localStorage: globalThis.localStorage,
  navigator: globalThis.navigator,
  crypto: globalThis.crypto,
};

function define(name: keyof typeof originals, value: unknown) {
  Object.defineProperty(globalThis, name, {
    value,
    configurable: true,
    writable: true,
  });
}

beforeEach(() => {
  const values = new Map<string, string>([[KEY, 'old-id']]);
  define('localStorage', {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => values.set(key, value),
    removeItem: (key: string) => values.delete(key),
  });
  define('navigator', {});
  define('crypto', {randomUUID: () => 'new-id'});
});

afterEach(() => {
  for (const [name, value] of Object.entries(originals))
    define(name as keyof typeof originals, value);
  jest.clearAllMocks();
});

test('reutiliza el id y la suscripción guardados en una lectura normal', async () => {
  jest
    .mocked(readWebPushTransport)
    .mockResolvedValue(subscription('https://push.example/old'));
  const {result} = await renderHook(() => useAccountPushDestination());

  const destination = await result.current!(
    new AbortController().signal,
    false,
  );

  expect(discardWebPushSubscription).not.toHaveBeenCalled();
  expect(destination).toEqual({
    id: 'old-id',
    platform: 'web',
    token: JSON.stringify({endpoint: 'https://push.example/old'}),
  });
});

test('al reemplazar descarta la suscripción y el id para registrar otros', async () => {
  jest
    .mocked(readWebPushTransport)
    .mockResolvedValue(subscription('https://push.example/new'));
  const {result} = await renderHook(() => useAccountPushDestination());

  const destination = await result.current!(
    new AbortController().signal,
    false,
    true,
  );

  expect(discardWebPushSubscription).toHaveBeenCalledTimes(1);
  expect(destination).toEqual({
    id: 'new-id',
    platform: 'web',
    token: JSON.stringify({endpoint: 'https://push.example/new'}),
  });
  expect(localStorage.getItem(KEY)).toBe('new-id');
});
