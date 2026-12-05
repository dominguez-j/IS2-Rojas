import type {UsernameStore} from './usernameStorage';

const USERNAME_KEY = 'discordia.username';

function getStorage(): Storage | null {
  try {
    if (typeof window !== 'undefined' && window.localStorage) {
      return window.localStorage;
    }
    return null;
  } catch {
    return null;
  }
}

export const usernameStorage: UsernameStore = {
  async getUsername(): Promise<string | null> {
    return getStorage()?.getItem(USERNAME_KEY) ?? null;
  },

  async setUsername(username: string): Promise<void> {
    getStorage()?.setItem(USERNAME_KEY, username);
  },

  async clear(): Promise<void> {
    getStorage()?.removeItem(USERNAME_KEY);
  },
};
