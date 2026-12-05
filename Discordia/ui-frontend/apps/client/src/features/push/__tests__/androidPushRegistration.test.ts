import {renderHook} from '@testing-library/react-native';
import {ApiClient, Endpoints} from '@discordia/api-client';
import {PermissionStatus} from 'expo';
import * as Notifications from 'expo-notifications';
import * as SecureStore from 'expo-secure-store';

import {useAccountPushDestination} from '../data/accountPushDestination.android';
import {
  readAndroidPushPause,
  readAndroidPushTransport,
  setAndroidPushPause,
  syncAndroidInstallation,
} from '../data/androidPushRegistration.android';

jest.mock('@discordia/config', () => ({
  getApiBaseUrl: () => 'https://gateway.example',
  getEnvironment: () => 'test',
  isAndroidPushEnabled: () => true,
}));
jest.mock('expo-constants', () => ({
  __esModule: true,
  default: {
    easConfig: null,
    expoConfig: {extra: {eas: {projectId: 'existing-project'}}},
  },
}));
jest.mock('expo-crypto', () => ({randomUUID: () => 'installation-id'}));
jest.mock('expo-notifications', () => ({
  AndroidImportance: {DEFAULT: 3},
  getExpoPushTokenAsync: jest.fn(),
  getPermissionsAsync: jest.fn(),
  requestPermissionsAsync: jest.fn(),
  setNotificationChannelAsync: jest.fn(),
}));
jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(),
  setItemAsync: jest.fn(),
}));

const storageKey =
  'discordia.push.existing-project.https_3A_2F_2Fgateway.example';
const getExpoToken = jest.mocked(Notifications.getExpoPushTokenAsync);
const getPermissions = jest.mocked(Notifications.getPermissionsAsync);
const requestPermissions = jest.mocked(Notifications.requestPermissionsAsync);
const readInstallation = jest.mocked(SecureStore.getItemAsync);
const writeInstallation = jest.mocked(SecureStore.setItemAsync);

function permissions(
  granted: boolean,
  canAskAgain = true,
): Notifications.NotificationPermissionsStatus {
  return {
    granted,
    canAskAgain,
    expires: 'never',
    status: granted ? PermissionStatus.GRANTED : PermissionStatus.DENIED,
  };
}

function setup() {
  const api = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => null,
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
  });
  const response = new Response(null, {
    status: 204,
    headers: {ETag: '"expo-version"'},
  });
  const put = jest.fn().mockResolvedValue(response);
  jest.spyOn(api, 'requestResponse').mockImplementation((path, options) => {
    if (options?.method === 'PUT') return put(path, options);
    return Promise.resolve(
      new Response(
        JSON.stringify({
          expiresAt: '2099-01-01T00:00:00Z',
          paused: false,
          active: true,
        }),
        {headers: {ETag: '"expo-version"'}},
      ),
    );
  });
  return {api, put, abort: new AbortController()};
}

beforeEach(() => {
  jest.resetAllMocks();
  getPermissions.mockResolvedValue(permissions(true));
  getExpoToken.mockResolvedValue({
    type: 'expo',
    data: 'ExpoPushToken[android]',
  });
  readInstallation.mockResolvedValue(null);
});

test('registers an Expo push token using the saved installation ID and ETag', async () => {
  readInstallation.mockResolvedValue(
    JSON.stringify({id: 'existing-id', etag: '"legacy-version"'}),
  );
  const {api, put, abort} = setup();

  await syncAndroidInstallation(api, abort.signal);

  expect(Notifications.setNotificationChannelAsync).toHaveBeenCalledWith(
    'default',
    {
      name: 'Mensajes',
      importance: Notifications.AndroidImportance.DEFAULT,
    },
  );
  expect(getExpoToken).toHaveBeenCalledWith({projectId: 'existing-project'});
  expect(readInstallation).toHaveBeenCalledWith(storageKey);
  expect(put).toHaveBeenCalledWith(
    Endpoints.notifications.installation('existing-id'),
    {
      method: 'PUT',
      body: {
        platform: 'android',
        provider: 'expo',
        token: 'ExpoPushToken[android]',
      },
      headers: {'If-Match': '"legacy-version"'},
      signal: abort.signal,
    },
  );
  expect(writeInstallation).toHaveBeenCalledWith(
    storageKey,
    JSON.stringify({id: 'existing-id', etag: '"expo-version"'}),
  );
});

test('requests a new Expo token when the native Android token rotates', async () => {
  const {api, put, abort} = setup();

  const devicePushToken = {type: 'android', data: 'native:rotated'} as const;
  getExpoToken.mockResolvedValue({
    type: 'expo',
    data: 'ExpoPushToken[rotated]',
  });

  await syncAndroidInstallation(api, abort.signal, devicePushToken);

  expect(getExpoToken).toHaveBeenCalledWith({
    projectId: 'existing-project',
    devicePushToken,
  });
  expect(put).toHaveBeenCalledWith(
    Endpoints.notifications.installation('installation-id'),
    {
      method: 'PUT',
      body: {
        platform: 'android',
        provider: 'expo',
        token: 'ExpoPushToken[rotated]',
      },
      headers: undefined,
      signal: abort.signal,
    },
  );
});

test('does not fetch or register a token after permission is denied', async () => {
  const {api, put, abort} = setup();
  getPermissions.mockResolvedValue(permissions(false));
  requestPermissions.mockResolvedValue(permissions(false, false));

  await expect(
    syncAndroidInstallation(api, abort.signal, undefined, false, true),
  ).resolves.toBe('denied');

  expect(requestPermissions).toHaveBeenCalledTimes(1);
  expect(getExpoToken).not.toHaveBeenCalled();
  expect(put).not.toHaveBeenCalled();
});

test.each([
  {type: 'ios', data: 'apns-token'},
  {type: 'android', data: ''},
] as const)('does not register an unusable token ($type)', async token => {
  const {api, put, abort} = setup();

  await syncAndroidInstallation(api, abort.signal, token);

  expect(put).not.toHaveBeenCalled();
  expect(writeInstallation).not.toHaveBeenCalled();
});

test('ignores an Expo token if the session ends during token acquisition', async () => {
  const {api, put, abort} = setup();
  getExpoToken.mockImplementationOnce(async () => {
    abort.abort();
    return {type: 'expo', data: 'ExpoPushToken[after-logout]'};
  });

  await syncAndroidInstallation(api, abort.signal);

  expect(put).not.toHaveBeenCalled();
  expect(writeInstallation).not.toHaveBeenCalled();
});

test('renews the same installation with the stored ETag when due', async () => {
  const {api, put, abort} = setup();
  await syncAndroidInstallation(api, abort.signal);
  readInstallation.mockResolvedValue(
    JSON.stringify({
      id: 'installation-id',
      etag: '"expo-version"',
      expiresAt: '2000-01-01T00:00:00Z',
    }),
  );

  await syncAndroidInstallation(api, abort.signal);

  expect(put).toHaveBeenCalledTimes(2);
  expect(put).toHaveBeenLastCalledWith(
    Endpoints.notifications.installation('installation-id'),
    {
      method: 'PUT',
      body: {
        platform: 'android',
        provider: 'expo',
        token: 'ExpoPushToken[android]',
      },
      headers: {'If-Match': '"expo-version"'},
      signal: abort.signal,
    },
  );
});

test('avoids Expo and NS requests during a refresh with more than a day remaining', async () => {
  const {api, put, abort} = setup();
  readInstallation.mockResolvedValue(
    JSON.stringify({
      id: 'installation-id',
      etag: '"expo-version"',
      expiresAt: '2099-01-01T00:00:00Z',
    }),
  );
  await syncAndroidInstallation(api, abort.signal);
  expect(getExpoToken).not.toHaveBeenCalled();
  expect(put).not.toHaveBeenCalled();
});

test('reads the confirmed pause and sends If-Match on an explicit change', async () => {
  const {api, abort} = setup();
  readInstallation.mockResolvedValue(JSON.stringify({id: 'existing-id'}));
  const lease = await readAndroidPushPause(api, abort.signal);
  expect(lease).toEqual({
    id: 'existing-id',
    etag: '"expo-version"',
    paused: false,
  });
  const request = jest.mocked(api.requestResponse);
  request.mockResolvedValueOnce(
    new Response(null, {status: 204, headers: {ETag: '"paused"'}}),
  );
  await expect(
    setAndroidPushPause(api, lease!, true, abort.signal),
  ).resolves.toBe('"paused"');
  expect(request).toHaveBeenLastCalledWith(
    Endpoints.notifications.installation('existing-id'),
    {
      method: 'PATCH',
      body: {paused: true},
      headers: {'If-Match': '"expo-version"'},
      signal: abort.signal,
    },
  );
});

test('Android espera una acción explícita antes de pedir permiso en el flujo multicuenta', async () => {
  getPermissions.mockResolvedValue(permissions(false));
  requestPermissions.mockResolvedValue(permissions(true));
  expect(await readAndroidPushTransport('existing-project', false)).toBe(
    'prompt',
  );
  expect(getExpoToken).not.toHaveBeenCalled();
  expect(requestPermissions).not.toHaveBeenCalled();
  expect(await readAndroidPushTransport('existing-project', true)).toEqual({
    token: 'ExpoPushToken[android]',
  });
  expect(requestPermissions).toHaveBeenCalledTimes(1);
});

test('single-account sync offers permission without opening the Android dialog', async () => {
  const {api, put, abort} = setup();
  getPermissions.mockResolvedValue(permissions(false));
  requestPermissions.mockResolvedValue(permissions(true));

  await expect(syncAndroidInstallation(api, abort.signal)).resolves.toBe(
    'prompt',
  );
  expect(requestPermissions).not.toHaveBeenCalled();
  expect(put).not.toHaveBeenCalled();

  await expect(
    syncAndroidInstallation(api, abort.signal, undefined, false, true),
  ).resolves.toBe('enabled');
  expect(requestPermissions).toHaveBeenCalledTimes(1);
  expect(put).toHaveBeenCalledTimes(1);
});

test('multi-account sync waits for activation and does not repeat a dismissed dialog', async () => {
  getPermissions.mockResolvedValue(permissions(false));
  requestPermissions.mockResolvedValue(permissions(false));
  const {result} = await renderHook(useAccountPushDestination);
  const abort = new AbortController();

  await expect(result.current?.(abort.signal, false)).resolves.toBe('prompt');
  expect(requestPermissions).not.toHaveBeenCalled();
  await expect(result.current?.(abort.signal, true)).resolves.toBe('dismissed');
  await expect(result.current?.(abort.signal, false)).resolves.toBe('prompt');
  expect(requestPermissions).toHaveBeenCalledTimes(1);

  getPermissions.mockResolvedValue(permissions(true));
  await expect(result.current?.(abort.signal, false)).resolves.toMatchObject({
    platform: 'android',
    token: 'ExpoPushToken[android]',
  });
});
