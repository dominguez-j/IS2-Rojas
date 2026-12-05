import * as Crypto from 'expo-crypto';
import * as SecureStore from 'expo-secure-store';

import type {DevicePinCredentials, DevicePinStore} from './devicePinStorage';

const DEVICE_ID_KEY = 'discordia.deviceId';
const DEVICE_SECRET_KEY = 'discordia.devicePinSecret';

export const devicePinStorage: DevicePinStore = {
  isSupported: true,

  async getOrCreateDeviceId(): Promise<string> {
    const existing = await SecureStore.getItemAsync(DEVICE_ID_KEY);
    if (existing) {
      return existing;
    }
    const deviceId = Crypto.randomUUID();
    await SecureStore.setItemAsync(DEVICE_ID_KEY, deviceId);
    return deviceId;
  },

  async getCredentials(): Promise<DevicePinCredentials | null> {
    const [deviceId, deviceSecret] = await Promise.all([
      SecureStore.getItemAsync(DEVICE_ID_KEY),
      SecureStore.getItemAsync(DEVICE_SECRET_KEY),
    ]);
    return deviceId && deviceSecret ? {deviceId, deviceSecret} : null;
  },

  async saveCredentials({
    deviceId,
    deviceSecret,
  }: DevicePinCredentials): Promise<void> {
    await SecureStore.setItemAsync(DEVICE_ID_KEY, deviceId);
    await SecureStore.setItemAsync(DEVICE_SECRET_KEY, deviceSecret);
  },
};
