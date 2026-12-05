import type {DeviceInstallationStore} from './deviceInstallationStorage';

const key = 'discordia.deviceLastUsername';

export const deviceInstallationStorage: DeviceInstallationStore = {
  async read() {
    try {
      return {lastUsername: window.localStorage.getItem(key) ?? undefined};
    } catch {
      return {};
    }
  },
  async write({lastUsername}) {
    try {
      if (lastUsername) window.localStorage.setItem(key, lastUsername);
      else window.localStorage.removeItem(key);
    } catch {
      // La preferencia es opcional y la credencial sigue en la cookie HttpOnly.
    }
  },
};
