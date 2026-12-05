import React from 'react';
import {act, renderHook, waitFor} from '@testing-library/react-native';

import {ApiClient} from '@discordia/api-client';
import type {TokenStore} from '@discordia/api-client';
import {
  DevicePinNotConfiguredError,
  InvalidCredentialsError,
  PinLockedError,
} from '@discordia/contracts';

import {AuthProvider} from '../src/AuthProvider';
import {useAuth} from '../src/AuthContext';
import type {
  DevicePinCredentials,
  DevicePinStore,
} from '../src/devicePinStorage';

function response(status: number, body: unknown): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  } as Response;
}

function createDevicePinStore(
  initial: DevicePinCredentials | null,
): DevicePinStore {
  let credentials = initial;
  return {
    isSupported: true,
    getOrCreateDeviceId: async () => 'device-1234',
    getCredentials: async () => credentials,
    saveCredentials: jest.fn(async (next: DevicePinCredentials) => {
      credentials = next;
    }),
  };
}

async function setup(
  fetchFn: jest.Mock,
  credentials: DevicePinCredentials | null = null,
) {
  const tokenStore: TokenStore = {
    getAccessToken: () => 'access',
    getRefreshToken: async () => null,
    setTokens: jest.fn().mockResolvedValue(undefined),
    clear: jest.fn().mockResolvedValue(undefined),
  };
  const devicePinStore = createDevicePinStore(credentials);
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore,
    fetchFn,
  });
  const wrapper = ({children}: {children: React.ReactNode}) => (
    <AuthProvider
      accountSwitcherEnabled={false}
      tokenStore={tokenStore}
      devicePinStore={devicePinStore}
      apiClient={client}>
      {children}
    </AuthProvider>
  );
  const hook = await renderHook(() => useAuth(), {wrapper});
  await waitFor(() =>
    expect(hook.result.current.status).toBe('unauthenticated'),
  );
  return {...hook, tokenStore, devicePinStore};
}

const CREDENTIALS = {deviceId: 'device-1234', deviceSecret: 'secret'};

describe('AuthProvider: ingreso con PIN', () => {
  it('detecta el PIN guardado en el dispositivo', async () => {
    const {result} = await setup(jest.fn(), CREDENTIALS);

    await waitFor(() => expect(result.current.hasDevicePin).toBe(true));
    expect(result.current.devicePinSupported).toBe(true);
  });

  it('ingresa con el PIN y las credenciales del dispositivo', async () => {
    const fetchFn = jest.fn(async () =>
      response(200, {accessToken: 'access', refreshToken: 'refresh'}),
    );
    const {result, tokenStore} = await setup(fetchFn, CREDENTIALS);

    await act(async () => result.current.signInWithPin('482915'));

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/auth/pin',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({...CREDENTIALS, pin: '482915'}),
      }),
    );
    expect(tokenStore.setTokens).toHaveBeenCalledWith('access', 'refresh');
    expect(result.current.status).toBe('authenticated');
  });

  it('traduce el 423 del gateway a PinLockedError', async () => {
    const fetchFn = jest.fn(async () => response(423, {error: 'pin_locked'}));
    const {result} = await setup(fetchFn, CREDENTIALS);

    await expect(result.current.signInWithPin('000000')).rejects.toBeInstanceOf(
      PinLockedError,
    );
  });

  it('traduce un PIN incorrecto a InvalidCredentialsError', async () => {
    const fetchFn = jest.fn(async () =>
      response(400, {error: 'invalid_credentials'}),
    );
    const {result} = await setup(fetchFn, CREDENTIALS);

    await expect(result.current.signInWithPin('000000')).rejects.toBeInstanceOf(
      InvalidCredentialsError,
    );
  });

  it('no llama al gateway si el dispositivo no tiene PIN', async () => {
    const fetchFn = jest.fn();
    const {result} = await setup(fetchFn);

    await expect(result.current.signInWithPin('482915')).rejects.toBeInstanceOf(
      DevicePinNotConfiguredError,
    );
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('configura el PIN y guarda el secreto que devuelve el backend', async () => {
    const fetchFn = jest.fn(async () => response(201, CREDENTIALS));
    const {result, devicePinStore} = await setup(fetchFn);

    await act(async () =>
      result.current.configureDevicePin({
        pin: '482915',
        password: 'Password123',
      }),
    );

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/me/device-pins',
      expect.objectContaining({
        method: 'POST',
        body: JSON.stringify({
          deviceId: 'device-1234',
          pin: '482915',
          password: 'Password123',
          twoFactorCode: null,
        }),
      }),
    );
    expect(devicePinStore.saveCredentials).toHaveBeenCalledWith(CREDENTIALS);
    expect(result.current.hasDevicePin).toBe(true);
  });
});
