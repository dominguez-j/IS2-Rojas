import type {TokenStore} from '@discordia/api-client';

export type {TokenStore} from '@discordia/api-client';

export const tokenStorage: TokenStore = {
  getAccessToken(): string | null {
    throw new Error('tokenStorage no implementado para esta plataforma');
  },
  async getRefreshToken(): Promise<string | null> {
    throw new Error('tokenStorage no implementado para esta plataforma');
  },
  async setTokens(): Promise<void> {
    throw new Error('tokenStorage no implementado para esta plataforma');
  },
  async clear(): Promise<void> {
    throw new Error('tokenStorage no implementado para esta plataforma');
  },
};
