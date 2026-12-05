import React from 'react';
import {act, renderHook, waitFor} from '@testing-library/react-native';

import {ApiClient} from '@discordia/api-client';
import type {TokenStore} from '@discordia/api-client';
import {
  InvalidTwoFactorCodeError,
  TwoFactorChallengeExpiredError,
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

const CHALLENGE = {
  twoFactorRequired: true,
  challengeToken: 'challenge-1',
  expiresIn: 300,
};
const SESSION = {
  accessToken: 'access',
  refreshToken: 'refresh',
  tokenType: 'Bearer',
  expiresIn: 900,
  refreshExpiresIn: 2592000,
};

async function setup(fetchFn: jest.Mock) {
  const tokenStore: TokenStore = {
    getAccessToken: () => 'access',
    getRefreshToken: async () => null,
    setTokens: jest.fn().mockResolvedValue(undefined),
    clear: jest.fn().mockResolvedValue(undefined),
  };
  const usernameStore: UsernameStore = {
    getUsername: async () => null,
    setUsername: jest.fn().mockResolvedValue(undefined),
    clear: jest.fn().mockResolvedValue(undefined),
  };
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
    expect(hook.result.current.status).toBe('unauthenticated'),
  );
  return {...hook, tokenStore};
}

describe('AuthProvider: segundo factor', () => {
  it('no da la sesión si el login pide el segundo factor', async () => {
    const fetchFn = jest.fn(async () => response(200, CHALLENGE));
    const {result, tokenStore} = await setup(fetchFn);

    let outcome: string | undefined;
    await act(async () => {
      outcome = await result.current.signIn('nova_user', 'Abcd1234');
    });

    expect(outcome).toBe('two-factor-required');
    expect(result.current.twoFactorPending).toBe(true);
    expect(result.current.status).toBe('unauthenticated');
    expect(tokenStore.setTokens).not.toHaveBeenCalled();
  });

  it('completa el login con el código y el desafío pendiente', async () => {
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(response(200, CHALLENGE))
      .mockResolvedValueOnce(
        response(200, {
          ...SESSION,
          recoveryCodeUsed: true,
          remainingRecoveryCodes: 9,
        }),
      );
    const {result, tokenStore} = await setup(fetchFn);
    await act(async () => {
      await result.current.signIn('nova_user', 'Abcd1234');
    });

    let outcome: unknown;
    await act(async () => {
      outcome = await result.current.verifyTwoFactor('k7mq-2xpd');
    });

    expect(fetchFn).toHaveBeenLastCalledWith(
      'https://gateway.example/api/v1/auth/two-factor',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({
          challengeToken: 'challenge-1',
          code: 'k7mq-2xpd',
        }),
      }),
    );
    expect(outcome).toEqual({
      recoveryCodeUsed: true,
      remainingRecoveryCodes: 9,
    });
    expect(tokenStore.setTokens).toHaveBeenCalledWith('access', 'refresh');
    expect(result.current.status).toBe('authenticated');
    expect(result.current.username).toBe('nova_user');
    expect(result.current.twoFactorPending).toBe(false);
  });

  it('un código incorrecto mantiene el desafío para reintentar', async () => {
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(response(200, CHALLENGE))
      .mockResolvedValueOnce(response(400, {error: 'invalid_two_factor_code'}));
    const {result} = await setup(fetchFn);
    await act(async () => {
      await result.current.signIn('nova_user', 'Abcd1234');
    });

    await act(async () => {
      await expect(
        result.current.verifyTwoFactor('000000'),
      ).rejects.toBeInstanceOf(InvalidTwoFactorCodeError);
    });

    expect(result.current.twoFactorPending).toBe(true);
    expect(result.current.status).toBe('unauthenticated');
  });

  it('al agotar los intentos descarta el desafío', async () => {
    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce(response(200, CHALLENGE))
      .mockResolvedValueOnce(
        response(401, {error: 'two_factor_attempts_exceeded'}),
      );
    const {result} = await setup(fetchFn);
    await act(async () => {
      await result.current.signIn('nova_user', 'Abcd1234');
    });

    let error: unknown;
    await act(async () => {
      error = await result.current
        .verifyTwoFactor('000000')
        .catch(caught => caught);
    });

    expect(error).toBeInstanceOf(TwoFactorChallengeExpiredError);
    expect((error as TwoFactorChallengeExpiredError).attemptsExceeded).toBe(
      true,
    );
    expect(result.current.twoFactorPending).toBe(false);
  });

  it('sin login pendiente no llama al gateway', async () => {
    const fetchFn = jest.fn();
    const {result} = await setup(fetchFn);

    await expect(
      result.current.verifyTwoFactor('123456'),
    ).rejects.toBeInstanceOf(TwoFactorChallengeExpiredError);
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('cancelar descarta el login pendiente', async () => {
    const {result} = await setup(jest.fn(async () => response(200, CHALLENGE)));
    await act(async () => {
      await result.current.signIn('nova_user', 'Abcd1234');
    });

    await act(async () => result.current.cancelTwoFactor());

    expect(result.current.twoFactorPending).toBe(false);
  });
});
