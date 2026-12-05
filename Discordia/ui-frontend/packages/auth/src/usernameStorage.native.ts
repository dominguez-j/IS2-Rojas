import * as SecureStore from 'expo-secure-store';
import type {UsernameStore} from './usernameStorage';

const USERNAME_KEY = 'discordia.username';

export const usernameStorage: UsernameStore = {
  async getUsername(): Promise<string | null> {
    return SecureStore.getItemAsync(USERNAME_KEY);
  },

  async setUsername(username: string): Promise<void> {
    await SecureStore.setItemAsync(USERNAME_KEY, username);
  },

  async clear(): Promise<void> {
    await SecureStore.deleteItemAsync(USERNAME_KEY);
  },
};
