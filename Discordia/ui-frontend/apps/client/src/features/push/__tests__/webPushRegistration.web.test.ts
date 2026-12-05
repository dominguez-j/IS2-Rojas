import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';

import {
  PROMPT_SNOOZE_MS,
  decodeApplicationServerKey,
  discardWebPushSubscription,
  isPromptSnoozed,
  snoozePrompt,
  readWebPushTransport,
  readWebPushPause,
  setWebPushPause,
  supportsWebPush,
  syncWebPushInstallation,
} from '../data/webPushRegistration.web';

jest.mock('@discordia/config', () => ({
  getApiBaseUrl: () => 'https://gateway.example',
}));

const PUBLIC_KEY =
  'BEl62iUYgUivxIkv69yViEuiBIa-Ib9-SkvMeAtA3LFgDzkrxZJjSgSnfckjBJuBkr3qBUYIHBQFLXYp5Nksh8U';
const SUBSCRIPTION = {
  endpoint: 'https://push.example/abc',
  keys: {p256dh: 'p', auth: 'a'},
};

type Globals = Record<
  'navigator' | 'window' | 'Notification' | 'localStorage' | 'crypto',
  unknown
>;
const originals: Partial<Globals> = {};

function define(name: keyof Globals, value: unknown) {
  if (!(name in originals))
    originals[name] = (globalThis as Record<string, unknown>)[name];
  Object.defineProperty(globalThis, name, {
    value,
    configurable: true,
    writable: true,
  });
}

function browser({
  permission = 'granted',
  requested = 'granted',
  existing = false,
} = {}) {
  const values = new Map<string, string>();
  const subscribe = jest.fn().mockResolvedValue({toJSON: () => SUBSCRIPTION});
  const getSubscription = jest
    .fn()
    .mockResolvedValue(existing ? {toJSON: () => SUBSCRIPTION} : null);
  const register = jest
    .fn()
    .mockResolvedValue({pushManager: {getSubscription, subscribe}});
  const requestPermission = jest.fn().mockResolvedValue(requested);
  define('Notification', {permission, requestPermission});
  define('window', {PushManager: class {}, Notification: {}});
  define('navigator', {serviceWorker: {register}});
  define('localStorage', {
    getItem: (key: string) => values.get(key) ?? null,
    setItem: (key: string, value: string) => values.set(key, value),
    removeItem: (key: string) => values.delete(key),
  });
  define('crypto', {randomUUID: () => 'installation-id'});
  return {values, subscribe, getSubscription, register, requestPermission};
}

function api(etag: string | null = '"v1"') {
  const requestResponse = jest.fn().mockResolvedValue({
    headers: new Headers(etag ? {ETag: etag} : {}),
    json: async () => ({
      expiresAt: '2099-01-01T00:00:00Z',
      active: true,
      paused: false,
    }),
  });
  return {client: {requestResponse} as unknown as ApiClient, requestResponse};
}

afterEach(() => {
  for (const [name, value] of Object.entries(originals)) {
    Object.defineProperty(globalThis, name, {
      value,
      configurable: true,
      writable: true,
    });
  }
  for (const key of Object.keys(originals))
    delete originals[key as keyof Globals];
});

describe('webPushRegistration (web)', () => {
  it('decodifica la clave pública VAPID en base64url', () => {
    expect(Array.from(decodeApplicationServerKey('AQID_w'))).toEqual([
      1, 2, 3, 255,
    ]);
  });

  it('no ofrece Web Push si el navegador no lo soporta', () => {
    define('navigator', {});
    define('window', {});
    expect(supportsWebPush()).toBe(false);
  });

  it('sin decisión del usuario queda en prompt y no registra nada', async () => {
    const env = browser({permission: 'default'});
    const {client, requestResponse} = api();

    const result = await syncWebPushInstallation(
      client,
      'ana',
      PUBLIC_KEY,
      new AbortController().signal,
      false,
    );

    expect(result).toBe('prompt');
    expect(env.requestPermission).not.toHaveBeenCalled();
    expect(env.register).not.toHaveBeenCalled();
    expect(requestResponse).not.toHaveBeenCalled();
  });

  it('con el permiso negado no se suscribe', async () => {
    browser({permission: 'default', requested: 'denied'});
    const {client, requestResponse} = api();

    const result = await syncWebPushInstallation(
      client,
      'ana',
      PUBLIC_KEY,
      new AbortController().signal,
      true,
    );

    expect(result).toBe('denied');
    expect(requestResponse).not.toHaveBeenCalled();
  });

  it('al activar se suscribe y registra la instalación web con su versión', async () => {
    const env = browser({permission: 'default'});
    const {client, requestResponse} = api();

    const result = await syncWebPushInstallation(
      client,
      'ana',
      PUBLIC_KEY,
      new AbortController().signal,
      true,
    );

    expect(result).toBe('enabled');
    expect(env.register).toHaveBeenCalledWith('/push-service-worker.js');
    expect(env.subscribe).toHaveBeenCalledWith(
      expect.objectContaining({
        userVisibleOnly: true,
        applicationServerKey: expect.any(Uint8Array),
      }),
    );
    expect(requestResponse).toHaveBeenCalledWith(
      Endpoints.notifications.installation('installation-id'),
      {
        method: 'PUT',
        body: {
          platform: 'web',
          provider: 'webpush',
          token: JSON.stringify(SUBSCRIPTION),
        },
        headers: undefined,
        signal: expect.any(AbortSignal),
      },
    );
    expect([...env.values.values()]).toContain(
      JSON.stringify({
        id: 'installation-id',
        etag: '"v1"',
        expiresAt: '2099-01-01T00:00:00Z',
      }),
    );
  });

  it('reutiliza la suscripción existente y falla si NS no devuelve la versión', async () => {
    const env = browser({existing: true});
    const {client} = api(null);

    await expect(
      syncWebPushInstallation(
        client,
        'ana',
        PUBLIC_KEY,
        new AbortController().signal,
        false,
      ),
    ).rejects.toThrow('ETag');
    expect(env.subscribe).not.toHaveBeenCalled();
  });

  it('recuerda el "Ahora no" por usuario durante un tiempo', () => {
    browser();
    const now = 1_000_000;

    snoozePrompt('ana', now);

    expect(isPromptSnoozed('ana', now + 1)).toBe(true);
    expect(isPromptSnoozed('bruno', now + 1)).toBe(false);
    expect(isPromptSnoozed('ana', now + PROMPT_SNOOZE_MS + 1)).toBe(false);
  });
});

it('evita volver a registrar durante refresh cuando la vigencia supera un día', async () => {
  const env = browser({existing: true});
  const {client, requestResponse} = api();
  env.values.set(
    'discordia.web-push.ana.https%3A%2F%2Fgateway.example',
    JSON.stringify({id: 'installation-id', expiresAt: '2099-01-01T00:00:00Z'}),
  );
  await expect(
    syncWebPushInstallation(
      client,
      'ana',
      PUBLIC_KEY,
      new AbortController().signal,
      false,
    ),
  ).resolves.toBe('enabled');
  expect(env.register).not.toHaveBeenCalled();
  expect(requestResponse).not.toHaveBeenCalled();
});

test('reusa la suscripción física al leerla para otra cuenta', async () => {
  const {subscribe, getSubscription, requestPermission} = browser({
    existing: true,
  });
  const first = await readWebPushTransport(PUBLIC_KEY, false);
  expect(await readWebPushTransport(PUBLIC_KEY, false)).toEqual(first);
  expect(getSubscription).toHaveBeenCalledTimes(2);
  expect(subscribe).not.toHaveBeenCalled();
  expect(requestPermission).not.toHaveBeenCalled();
});

it('actualiza la pausa web con el ETag vigente y reintenta una vez ante 412', async () => {
  const {values} = browser();
  const key = 'discordia.web-push.ana.https%3A%2F%2Fgateway.example';
  values.set(key, JSON.stringify({id: 'web-id', etag: '"stored"'}));
  const {client, requestResponse} = api();
  const lease = (version: string) => ({
    headers: new Headers({ETag: version}),
    json: async () => ({
      active: true,
      paused: false,
      expiresAt: '2099-01-01T00:00:00Z',
    }),
  });
  requestResponse
    .mockResolvedValueOnce(lease('"initial"'))
    .mockResolvedValueOnce(lease('"initial"'))
    .mockRejectedValueOnce(new ApiError(412, undefined))
    .mockResolvedValueOnce(lease('"new"'))
    .mockResolvedValueOnce({headers: new Headers({ETag: '"paused"'})});

  const signal = new AbortController().signal;
  await expect(readWebPushPause(client, 'ana', signal)).resolves.toBe(false);
  await setWebPushPause(client, 'ana', true, signal);

  const path = Endpoints.notifications.installation('web-id');
  expect(requestResponse).toHaveBeenNthCalledWith(3, path, {
    method: 'PATCH',
    body: {paused: true},
    headers: {'If-Match': '"initial"'},
    signal,
  });
  expect(requestResponse).toHaveBeenNthCalledWith(5, path, {
    method: 'PATCH',
    body: {paused: true},
    headers: {'If-Match': '"new"'},
    signal,
  });
  expect(JSON.parse(values.get(key)!)).toEqual({
    id: 'web-id',
    etag: '"paused"',
  });
});

test('da de baja la suscripción física para que la próxima lectura cree otra', async () => {
  const env = browser();
  const unsubscribe = jest.fn().mockResolvedValue(true);
  env.getSubscription.mockResolvedValueOnce({
    toJSON: () => SUBSCRIPTION,
    unsubscribe,
  });

  await discardWebPushSubscription();
  const next = await readWebPushTransport(PUBLIC_KEY, false);

  expect(unsubscribe).toHaveBeenCalledTimes(1);
  expect(env.subscribe).toHaveBeenCalledTimes(1);
  expect(next).toEqual(expect.objectContaining({createdSubscription: true}));
});

test('dar de baja sin suscripción previa no falla', async () => {
  browser();
  await expect(discardWebPushSubscription()).resolves.toBeUndefined();
});
