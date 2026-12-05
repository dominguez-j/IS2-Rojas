import {
  ApiClient,
  InvalidRefreshTokenError,
  TransientRefreshError,
} from '../src/ApiClient';
import type {TokenStore} from '../src/TokenStore';
import {Endpoints} from '../src/endpoints';

function fakeResponse(status: number, body: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
  } as Response;
}

function makeTokenStore(initial?: {
  access?: string | null;
  refresh?: string | null;
}) {
  let access = initial?.access ?? null;
  let refresh = initial?.refresh ?? null;

  const store: TokenStore = {
    getAccessToken: () => access,
    getRefreshToken: async () => refresh,
    setTokens: async (nextAccess, nextRefresh) => {
      access = nextAccess;
      if (nextRefresh !== undefined) {
        refresh = nextRefresh;
      }
    },
    clear: async () => {
      access = null;
      refresh = null;
    },
  };

  return {
    store,
    get access() {
      return access;
    },
    get refresh() {
      return refresh;
    },
  };
}

describe('ApiClient', () => {
  it('envía el PUT con una señal compatible con React Native', async () => {
    const controller = new AbortController();
    Object.defineProperty(controller.signal, 'throwIfAborted', {
      value: undefined,
    });
    const {store} = makeTokenStore({access: 'test-access'});
    const fetchFn = jest.fn(async () => fakeResponse(204, ''));
    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: store,
      fetchFn,
    });
    const path = Endpoints.notifications.installation('device-id');

    await client.requestResponse(path, {
      method: 'PUT',
      signal: controller.signal,
    });

    expect(fetchFn).toHaveBeenCalledWith(
      `http://gateway.test${path}`,
      expect.objectContaining({method: 'PUT', signal: controller.signal}),
    );
  });

  it('cancela una señal abortada sin throwIfAborted ni reason antes de enviar', async () => {
    const controller = new AbortController();
    Object.defineProperties(controller.signal, {
      throwIfAborted: {value: undefined},
      reason: {value: undefined},
    });
    controller.abort();
    const {store} = makeTokenStore({access: 'test-access'});
    const fetchFn = jest.fn(async () => fakeResponse(204, ''));
    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: store,
      fetchFn,
    });

    await expect(
      client.requestResponse('/users/me', {signal: controller.signal}),
    ).rejects.toMatchObject({name: 'AbortError'});
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('adjunta el access token como Bearer y devuelve el body', async () => {
    const token = makeTokenStore({access: 'token-a'});
    const fetchFn = jest.fn(async () => fakeResponse(200, {ok: true}));

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      fetchFn,
    });

    const result = await client.request<{ok: boolean}>('/users/me');

    expect(result).toEqual({ok: true});
    expect(fetchFn).toHaveBeenCalledTimes(1);

    const [, init] = fetchFn.mock.calls[0] as [string, RequestInit];
    expect(init.headers).toEqual({Authorization: 'Bearer token-a'});
  });

  it('suma los headers propios del endpoint sin pisar Authorization', async () => {
    const token = makeTokenStore({access: 'token-a'});
    const fetchFn = jest.fn(async () => fakeResponse(201, {ok: true}));
    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      fetchFn,
    });

    await client.request('/points/purchases', {
      method: 'POST',
      body: {packageId: 'points-100'},
      headers: {'Idempotency-Key': 'key-1', Authorization: 'Bearer otro'},
    });

    const [, init] = fetchFn.mock.calls[0] as [string, RequestInit];
    expect(init.headers).toEqual({
      'Idempotency-Key': 'key-1',
      'Content-Type': 'application/json',
      Authorization: 'Bearer token-a',
    });
  });

  it('ante un 401 refresca una vez y reintenta con el nuevo token', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    let resourceCalls = 0;
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(200, {
          accessToken: 'token-b',
          refreshToken: 'refresh-2',
          tokenType: 'Bearer',
          expiresIn: 900,
          refreshExpiresIn: 2592000,
        });
      }

      resourceCalls += 1;
      if (resourceCalls === 1) {
        return fakeResponse(401, {error: 'invalid_token'});
      }
      return fakeResponse(200, {ok: true});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      fetchFn,
    });

    const listener = jest.fn();
    const unsubscribe = client.onSessionRefreshed(listener);
    const result = await client.request<{ok: boolean}>('/servers');

    expect(result).toEqual({ok: true});
    expect(fetchFn).toHaveBeenCalledTimes(3);
    expect(token.access).toBe('token-b');
    expect(token.refresh).toBe('refresh-2');
    expect(listener).toHaveBeenCalledTimes(1);
    unsubscribe();
    await client.refreshSession();
    expect(listener).toHaveBeenCalledTimes(1);
  });

  it('comparte una única promesa de refresh ante múltiples 401 concurrentes', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    let resourceCalls = 0;
    let refreshCalls = 0;

    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        refreshCalls += 1;
        return fakeResponse(200, {
          accessToken: 'token-b',
          refreshToken: 'refresh-2',
        });
      }

      resourceCalls += 1;
      if (resourceCalls <= 2) {
        return fakeResponse(401, {error: 'invalid_token'});
      }
      return fakeResponse(200, {ok: true});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      fetchFn,
    });

    const [first, second] = await Promise.all([
      client.request<{ok: boolean}>('/servers'),
      client.request<{ok: boolean}>('/channels'),
    ]);

    expect(first).toEqual({ok: true});
    expect(second).toEqual({ok: true});
    expect(refreshCalls).toBe(1);
  });

  it('si el refresh falla con 401 (token inválido), limpia la sesión y llama a onUnauthorized', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(401, {error: 'invalid_refresh_token'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      InvalidRefreshTokenError,
    );

    expect(token.access).toBeNull();
    expect(token.refresh).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('si el refresh falla con 400 (bad request), limpia la sesión y llama a onUnauthorized', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(400, {error: 'bad_request'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      InvalidRefreshTokenError,
    );

    expect(token.access).toBeNull();
    expect(token.refresh).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('si el refresh falla con 403 (forbidden), limpia la sesión y llama a onUnauthorized', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(403, {error: 'forbidden'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      InvalidRefreshTokenError,
    );

    expect(token.access).toBeNull();
    expect(token.refresh).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('si el refresh falla con 500 (server error), NO limpia la sesión y lanza TransientRefreshError', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(500, {error: 'internal_server_error'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      TransientRefreshError,
    );

    // Sesión NO debe limpiarse
    expect(token.access).toBe('expired');
    expect(token.refresh).toBe('refresh-1');
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it('si el refresh falla con 503 (service unavailable), NO limpia la sesión y lanza TransientRefreshError', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(503, {error: 'service_unavailable'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      TransientRefreshError,
    );

    expect(token.access).toBe('expired');
    expect(token.refresh).toBe('refresh-1');
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it('si el refresh falla por error de red, NO limpia la sesión y lanza TransientRefreshError', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        throw new TypeError('Network request failed');
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      TransientRefreshError,
    );

    expect(token.access).toBe('expired');
    expect(token.refresh).toBe('refresh-1');
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it('si el refresh falla con 429 (too many requests), NO limpia la sesión y lanza TransientRefreshError', async () => {
    const token = makeTokenStore({access: 'expired', refresh: 'refresh-1'});
    const onUnauthorized = jest.fn();
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(429, {error: 'too_many_requests'});
      }
      return fakeResponse(401, {error: 'invalid_token'});
    });

    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      tokenStore: token.store,
      onUnauthorized,
      fetchFn,
    });

    await expect(client.request('/servers')).rejects.toThrow(
      TransientRefreshError,
    );

    expect(token.access).toBe('expired');
    expect(token.refresh).toBe('refresh-1');
    expect(onUnauthorized).not.toHaveBeenCalled();
  });
});

describe('ApiClient con refresh token en cookie (web)', () => {
  function makeCookieStore() {
    let access: string | null = 'expired';
    const store: TokenStore = {
      refreshTokenInCookie: true,
      getAccessToken: () => access,
      getRefreshToken: async () => null,
      setTokens: async nextAccess => {
        access = nextAccess;
      },
      clear: async () => {
        access = null;
      },
    };
    return store;
  }

  it('envía /auth/* al origen de auth con credentials y X-Client, y el resto al gateway', async () => {
    const fetchFn = jest.fn(async () =>
      fakeResponse(200, {accessToken: 'token-a'}),
    );
    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      authBaseUrl: '',
      tokenStore: makeCookieStore(),
      fetchFn,
    });

    await client.request(Endpoints.auth.login, {
      method: 'POST',
      body: {identifier: 'a', password: 'b'},
      auth: false,
    });
    await client.request('/servers');

    expect(fetchFn).toHaveBeenNthCalledWith(1, Endpoints.auth.login, {
      method: 'POST',
      headers: {'Content-Type': 'application/json', 'X-Client': 'web'},
      body: JSON.stringify({identifier: 'a', password: 'b'}),
      credentials: 'include',
    });
    const [url, init] = fetchFn.mock.calls[1] as unknown as [
      string,
      RequestInit,
    ];
    expect(url).toBe('http://gateway.test/servers');
    expect(init.credentials).toBeUndefined();
  });

  it('ante un 401 refresca sin body: el refresh token viaja en la cookie', async () => {
    let resourceCalls = 0;
    const fetchFn = jest.fn(async (url: string) => {
      if (url.endsWith('/auth/refresh')) {
        return fakeResponse(200, {accessToken: 'token-b'});
      }
      resourceCalls += 1;
      return resourceCalls === 1
        ? fakeResponse(401, {})
        : fakeResponse(200, {ok: true});
    });
    const store = makeCookieStore();
    const client = new ApiClient({
      baseUrl: 'http://gateway.test',
      authBaseUrl: '',
      tokenStore: store,
      fetchFn,
    });

    await expect(client.request('/servers')).resolves.toEqual({ok: true});

    expect(fetchFn).toHaveBeenCalledWith(Endpoints.auth.refresh, {
      method: 'POST',
      headers: {'X-Client': 'web'},
      body: undefined,
      credentials: 'include',
    });
    expect(store.getAccessToken()).toBe('token-b');
  });
});
