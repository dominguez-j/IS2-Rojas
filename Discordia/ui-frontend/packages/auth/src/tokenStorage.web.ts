import type {TokenStore} from '@discordia/api-client';

// Clave donde versiones anteriores guardaban el refresh token en localStorage.
const LEGACY_REFRESH_TOKEN_KEY = 'discordia.refreshToken';
const SIGNED_OUT_KEY = 'discordia.signedOut';

let accessToken: string | null = null;
let signedOutInMemory = false;

function setSignedOut(value: boolean): void {
  signedOutInMemory = value;
  try {
    if (value) window.localStorage.setItem(SIGNED_OUT_KEY, '1');
    else window.localStorage.removeItem(SIGNED_OUT_KEY);
  } catch {
    /* El almacenamiento puede estar bloqueado; queda la marca en memoria. */
  }
}

function removeLegacyRefreshToken(): void {
  try {
    if (typeof window !== 'undefined') {
      window.localStorage?.removeItem(LEGACY_REFRESH_TOKEN_KEY);
    }
  } catch {
    // Storage bloqueado (modo privado, etc.): no hay nada que limpiar.
  }
}

removeLegacyRefreshToken();

/**
 * En web el refresh token vive en una cookie `HttpOnly` que el gateway setea y
 * el navegador envía solo a `/api/v1/auth/*`: JavaScript nunca puede leerlo, así que
 * un XSS no puede robarlo. El access token queda solo en memoria.
 */
export const tokenStorage: TokenStore = {
  refreshTokenInCookie: true,

  isSignedOut(): boolean {
    try {
      return (
        signedOutInMemory || window.localStorage.getItem(SIGNED_OUT_KEY) === '1'
      );
    } catch {
      return signedOutInMemory;
    }
  },

  getAccessToken(): string | null {
    return accessToken;
  },

  async getRefreshToken(): Promise<string | null> {
    return null;
  },

  async setTokens(nextAccessToken: string): Promise<void> {
    accessToken = nextAccessToken;
    setSignedOut(false);
  },

  async clear(): Promise<void> {
    accessToken = null;
    setSignedOut(true);
  },
};
