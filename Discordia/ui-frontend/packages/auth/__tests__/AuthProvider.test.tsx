import React from 'react';
import {act, renderHook, waitFor} from '@testing-library/react-native';

import {ApiClient} from '@discordia/api-client';
import type {TokenStore} from '@discordia/api-client';
import {
  EmailAlreadyExistsError,
  InvalidCredentialsError,
  UsernameAlreadyExistsError,
} from '@discordia/contracts';

import {AuthProvider} from '../src/AuthProvider';
import {useAuth} from '../src/AuthContext';
import type {UsernameStore} from '../src/usernameStorage';

function response(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  } as Response;
}

function createInMemoryUsernameStore(
  initial: string | null = null,
): UsernameStore {
  let username = initial;
  return {
    getUsername: async () => username,
    setUsername: async (value: string) => {
      username = value;
    },
    clear: async () => {
      username = null;
    },
  };
}

async function setup(
  fetchFn: jest.Mock,
  options: {refreshToken?: string | null; usernameStore?: UsernameStore} = {},
) {
  let accessToken: string | null = null;
  const tokenStore: TokenStore = {
    getAccessToken: () => accessToken,
    getRefreshToken: async () => options.refreshToken ?? null,
    setTokens: jest.fn(async (nextAccessToken: string) => {
      accessToken = nextAccessToken;
    }),
    clear: jest.fn().mockResolvedValue(undefined),
  };
  const usernameStore = options.usernameStore ?? createInMemoryUsernameStore();
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore,
    fetchFn,
  });
  const wrapper = ({children}: {children: React.ReactNode}) => (
    <AuthProvider
      accountSwitcherEnabled={false}
      tokenStore={tokenStore}
      usernameStore={usernameStore}
      apiClient={client}>
      {children}
    </AuthProvider>
  );
  const hook = await renderHook(() => useAuth(), {wrapper});
  await waitFor(() =>
    expect(['unauthenticated', 'authenticated']).toContain(
      hook.result.current.status,
    ),
  );
  return {...hook, tokenStore, usernameStore};
}

describe('AuthProvider: login y registro', () => {
  it('envía login al gateway y guarda tokens solo tras una respuesta exitosa', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest.fn(async () => response(200, tokens));
    const {result, tokenStore} = await setup(fetchFn);

    await act(async () => result.current.signIn('vos@ejemplo.com', 'Abcd1234'));

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/auth/login',
      {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({
          identifier: 'vos@ejemplo.com',
          password: 'Abcd1234',
        }),
      },
    );
    expect(tokenStore.setTokens).toHaveBeenCalledWith('access', 'refresh');
    expect(result.current.status).toBe('authenticated');
  });

  it('un 400 de login no guarda tokens ni autentica al usuario', async () => {
    const fetchFn = jest.fn(async () =>
      response(400, {detail: 'internal detail'}),
    );
    const {result, tokenStore} = await setup(fetchFn);

    await expect(
      result.current.signIn('vos@ejemplo.com', 'wrong'),
    ).rejects.toBeInstanceOf(InvalidCredentialsError);
    expect(tokenStore.setTokens).not.toHaveBeenCalled();
    expect(result.current.status).toBe('unauthenticated');
  });

  it('registra una cuenta sin autenticar ni guardar tokens antes del login', async () => {
    const fetchFn = jest.fn(async () =>
      response(201, {
        email: 'vos@ejemplo.com',
        username: 'nova_user',
        createdAt: '2026-10-02T00:00:00Z',
      }),
    );
    const {result, tokenStore} = await setup(fetchFn);
    const input = {
      email: 'vos@ejemplo.com',
      username: 'nova_user',
      password: "Abcd1234' OR '1'='1",
    };

    await expect(result.current.signUp(input)).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users',
      {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify(input),
      },
    );
    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(tokenStore.setTokens).not.toHaveBeenCalled();
    expect(result.current.status).toBe('unauthenticated');
  });

  it.each([
    ['email', EmailAlreadyExistsError],
    ['username', UsernameAlreadyExistsError],
  ])(
    'traduce un 409 de %s sin enviar Authorization',
    async (detail, errorType) => {
      const fetchFn = jest.fn(async () =>
        response(409, {detail: `${detail} already exists`}),
      );
      const {result, tokenStore} = await setup(fetchFn);
      const password = "Abcd1234' OR '1'='1";

      await expect(
        result.current.signUp({
          email: 'vos@ejemplo.com',
          username: 'nova_user',
          password,
        }),
      ).rejects.toBeInstanceOf(errorType);

      expect(fetchFn).toHaveBeenCalledWith(
        'https://gateway.example/api/v1/users',
        {
          method: 'POST',
          headers: {'Content-Type': 'application/json'},
          body: JSON.stringify({
            email: 'vos@ejemplo.com',
            username: 'nova_user',
            password,
          }),
        },
      );
      expect(tokenStore.setTokens).not.toHaveBeenCalled();
    },
  );
});

describe('AuthProvider: recupero de contraseña', () => {
  it('solicita el email de recupero mediante el endpoint público de usuarios', async () => {
    const fetchFn = jest.fn(async () => response(202, {}));
    const {result} = await setup(fetchFn);

    await act(async () => result.current.forgotPassword('vos@ejemplo.com'));

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/password-recovery-requests',
      {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({email: 'vos@ejemplo.com'}),
      },
    );
  });

  it('restablece la contraseña mediante el endpoint público de usuarios', async () => {
    const fetchFn = jest.fn(async () => response(204, {}));
    const {result} = await setup(fetchFn);

    await act(async () =>
      result.current.recoverPassword('recovery-token', 'Abcd1234'),
    );

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/password-resets',
      {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({
          token: 'recovery-token',
          newPassword: 'Abcd1234',
        }),
      },
    );
  });
});

describe('AuthProvider: username persistido al loguearse', () => {
  it('resuelve y guarda el username tras login por email usando el subject del token como username de lookup', async () => {
    const accessToken = 'e30.eyJzdWIiOiJub3ZhX3VzZXIifQ.sig';
    const fetchFn = jest.fn(async (url: string) =>
      url.endsWith('/auth/login')
        ? response(200, {accessToken, refreshToken: 'refresh'})
        : response(200, {
            profileId: 'profile-uuid',
            username: 'Nova_User',
            alias: 'Nova',
            description: '',
            state: 'ONLINE',
            metadata: {},
          }),
    );
    const {result, usernameStore} = await setup(fetchFn);

    await act(async () => result.current.signIn('vos@ejemplo.com', 'Abcd1234'));

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/nova_user',
      expect.objectContaining({
        method: 'GET',
        headers: {Authorization: `Bearer ${accessToken}`},
      }),
    );
    expect(result.current.username).toBe('nova_user');
    await expect(usernameStore.getUsername()).resolves.toBe('nova_user');
  });

  it('guarda el identifier como username cuando no tiene forma de email', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest.fn(async () => response(200, tokens));
    const {result, usernameStore} = await setup(fetchFn);

    await act(async () => result.current.signIn('nova_user', 'Abcd1234'));

    expect(result.current.username).toBe('nova_user');
    await expect(usernameStore.getUsername()).resolves.toBe('nova_user');
  });

  it('borra el username anterior al iniciar sesión con email para evitar cruzar cuentas', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest.fn(async () => response(200, tokens));
    const usernameStore = createInMemoryUsernameStore('nova_user');
    const {result} = await setup(fetchFn, {usernameStore});

    await act(async () => result.current.signIn('vos@ejemplo.com', 'Abcd1234'));

    expect(result.current.username).toBeNull();
    await expect(usernameStore.getUsername()).resolves.toBeNull();
  });

  it('restaura el username persistido al rehidratar la sesión con refresh token', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest.fn(async () => response(200, tokens));
    const usernameStore = createInMemoryUsernameStore('nova_user');
    const {result} = await setup(fetchFn, {
      refreshToken: 'stored-refresh',
      usernameStore,
    });

    await waitFor(() => expect(result.current.status).toBe('authenticated'));
    expect(result.current.username).toBe('nova_user');
  });

  it('limpia el username guardado al cerrar sesión', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(response(200, tokens))
      .mockResolvedValueOnce(response(200, {}));
    const {result, usernameStore} = await setup(fetchFn);

    await act(async () => result.current.signIn('nova_user', 'Abcd1234'));
    expect(result.current.username).toBe('nova_user');

    await act(async () => result.current.signOut());

    expect(result.current.username).toBeNull();
    await expect(usernameStore.getUsername()).resolves.toBeNull();
  });

  it('cierra la sesión local aunque el gateway rechace el logout con 401', async () => {
    const tokens = {accessToken: 'access', refreshToken: 'refresh'};
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(response(200, tokens))
      .mockResolvedValueOnce(response(401, {detail: 'invalid refresh token'}));
    const {result, tokenStore, usernameStore} = await setup(fetchFn);

    await act(async () => result.current.signIn('nova_user', 'Abcd1234'));
    expect(result.current.status).toBe('authenticated');

    await act(async () => {
      await expect(result.current.signOut()).resolves.toBeUndefined();
    });

    expect(result.current.status).toBe('unauthenticated');
    expect(result.current.username).toBeNull();
    expect(tokenStore.clear).toHaveBeenCalled();
    await expect(usernameStore.getUsername()).resolves.toBeNull();
    expect(fetchFn).toHaveBeenLastCalledWith(
      'https://gateway.example/api/v1/auth/logout',
      {
        method: 'POST',
        headers: {},
        body: undefined,
      },
    );
  });

  it('intenta el logout sin refresh token y libera la sesión si el backend no responde', async () => {
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(
        response(200, {accessToken: 'access', refreshToken: 'refresh'}),
      )
      .mockImplementationOnce(() => new Promise(() => {}));
    const {result, tokenStore} = await setup(fetchFn);
    await act(async () => result.current.signIn('nova_user', 'Abcd1234'));
    jest.useFakeTimers();
    try {
      await act(async () => {
        const logout = result.current.signOut();
        await jest.advanceTimersByTimeAsync(3000);
        await logout;
      });
      expect(fetchFn).toHaveBeenLastCalledWith(
        'https://gateway.example/api/v1/auth/logout',
        {
          method: 'POST',
          headers: {},
          body: undefined,
        },
      );
      expect(tokenStore.clear).toHaveBeenCalled();
      expect(result.current.status).toBe('unauthenticated');
    } finally {
      jest.useRealTimers();
    }
  });
});

describe('AuthProvider: refresh token en cookie HttpOnly (web)', () => {
  it('no restaura la cookie después de un logout local', async () => {
    const tokenStore: TokenStore = {
      refreshTokenInCookie: true,
      isSignedOut: () => true,
      getAccessToken: () => null,
      getRefreshToken: jest.fn().mockResolvedValue(null),
      setTokens: jest.fn().mockResolvedValue(undefined),
      clear: jest.fn().mockResolvedValue(undefined),
    };
    const fetchFn = jest.fn();
    const client = new ApiClient({
      baseUrl: 'https://gateway.example',
      tokenStore,
      fetchFn,
    });
    const wrapper = ({children}: {children: React.ReactNode}) => (
      <AuthProvider
        accountSwitcherEnabled={false}
        tokenStore={tokenStore}
        apiClient={client}>
        {children}
      </AuthProvider>
    );

    const {result} = await renderHook(() => useAuth(), {wrapper});
    await waitFor(() => expect(result.current.status).toBe('unauthenticated'));
    expect(tokenStore.getRefreshToken).not.toHaveBeenCalled();
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('al montar intenta el refresh sin body aunque JS no vea ningún refresh token', async () => {
    let accessToken: string | null = null;
    const tokenStore: TokenStore = {
      refreshTokenInCookie: true,
      getAccessToken: () => accessToken,
      getRefreshToken: async () => null,
      setTokens: jest.fn(async (next: string) => {
        accessToken = next;
      }),
      clear: jest.fn().mockResolvedValue(undefined),
    };
    const fetchFn = jest.fn(async (url: string) =>
      url.endsWith('/auth/refresh')
        ? response(200, {accessToken: 'access'})
        : response(404, {}),
    );
    const client = new ApiClient({
      baseUrl: 'https://gateway.example',
      authBaseUrl: '',
      tokenStore,
      fetchFn,
    });
    const wrapper = ({children}: {children: React.ReactNode}) => (
      <AuthProvider
        accountSwitcherEnabled={false}
        tokenStore={tokenStore}
        usernameStore={createInMemoryUsernameStore()}
        apiClient={client}>
        {children}
      </AuthProvider>
    );

    const {result} = await renderHook(() => useAuth(), {wrapper});

    await waitFor(() => expect(result.current.status).toBe('authenticated'));
    expect(fetchFn).toHaveBeenCalledWith('/api/v1/auth/refresh', {
      method: 'POST',
      headers: {'X-Client': 'web'},
      body: undefined,
      credentials: 'include',
    });
    expect(tokenStore.setTokens).toHaveBeenCalledWith('access', undefined);
  });
});
