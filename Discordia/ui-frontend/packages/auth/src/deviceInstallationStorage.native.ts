import * as SecureStore from 'expo-secure-store';
import type {
  DeviceInstallation,
  DeviceInstallationStore,
} from './deviceInstallationStorage';

const key = 'discordia.deviceInstallation';

export const deviceInstallationStorage: DeviceInstallationStore = {
  async read() {
    const encoded = await SecureStore.getItemAsync(key);
    if (!encoded) return {};
    const stored = JSON.parse(encoded) as DeviceInstallation | null;
    return {
      credential:
        typeof stored?.credential === 'string' ? stored.credential : undefined,
      lastUsername:
        typeof stored?.lastUsername === 'string'
          ? stored.lastUsername
          : undefined,
    };
  },
  async write(installation) {
    if (installation.credential)
      await SecureStore.setItemAsync(key, JSON.stringify(installation));
    else await SecureStore.deleteItemAsync(key);
  },
};
