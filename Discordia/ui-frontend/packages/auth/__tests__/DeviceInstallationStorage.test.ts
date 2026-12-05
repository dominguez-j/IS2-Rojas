import * as SecureStore from 'expo-secure-store';
import {deviceInstallationStorage as nativeStorage} from '../src/deviceInstallationStorage.native';
import {deviceInstallationStorage as webStorage} from '../src/deviceInstallationStorage.web';

jest.mock('expo-secure-store', () => ({
  getItemAsync: jest.fn(),
  setItemAsync: jest.fn(),
  deleteItemAsync: jest.fn(),
}));

it('keeps the native credential and preference in the dedicated SecureStore item', async () => {
  const installation = {credential: 'opaque-device', lastUsername: 'ana'};
  await nativeStorage.write(installation);
  const [key, encoded] = jest.mocked(SecureStore.setItemAsync).mock.calls[0];
  expect(key).toBe('discordia.deviceInstallation');
  jest.mocked(SecureStore.getItemAsync).mockResolvedValueOnce(encoded);
  expect(await nativeStorage.read()).toEqual(installation);
  await nativeStorage.write({});
  expect(SecureStore.deleteItemAsync).toHaveBeenCalledWith(key);
});

it('stores the web preference without writing the device credential in browser storage', async () => {
  const originalWindow = global.window;
  const setItem = jest.fn();
  const getItem = jest.fn().mockReturnValue('ana');
  Object.defineProperty(global, 'window', {
    configurable: true,
    value: {localStorage: {getItem, setItem}},
  });
  try {
    await webStorage.write({credential: 'ignored', lastUsername: 'ana'});
    expect(setItem.mock.calls).toEqual([
      ['discordia.deviceLastUsername', 'ana'],
    ]);
    expect(await webStorage.read()).toEqual({lastUsername: 'ana'});
  } finally {
    Object.defineProperty(global, 'window', {
      configurable: true,
      value: originalWindow,
    });
  }
});
