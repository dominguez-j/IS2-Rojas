import * as SecureStore from 'expo-secure-store';
import type {TokenStore} from '@discordia/api-client';

const REFRESH_TOKEN_KEY = 'discordia.refreshToken';

let accessToken: string | null = null;

export const tokenStorage: TokenStore = {
  getAccessToken(): string | null {
    return accessToken;
  },

  async getRefreshToken(): Promise<string | null> {
    return SecureStore.getItemAsync(REFRESH_TOKEN_KEY);
  },

  async setTokens(
    nextAccessToken: string,
    nextRefreshToken?: string,
  ): Promise<void> {
    accessToken = nextAccessToken;

    if (nextRefreshToken) {
      await SecureStore.setItemAsync(REFRESH_TOKEN_KEY, nextRefreshToken);
    }
  },

  async clear(): Promise<void> {
    accessToken = null;
    await SecureStore.deleteItemAsync(REFRESH_TOKEN_KEY);
  },
};
