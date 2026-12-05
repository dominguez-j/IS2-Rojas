export type TokenStore = {
  /**
   * `true` cuando el refresh token vive en una cookie HttpOnly que maneja el
   * navegador (web). En ese caso `getRefreshToken()` siempre devuelve `null`.
   */
  readonly refreshTokenInCookie?: boolean;
  /** Evita restaurar una cookie que el gateway no pudo borrar al cerrar sesión en web. */
  isSignedOut?(): boolean;
  getAccessToken(): string | null;
  getRefreshToken(): Promise<string | null>;
  setTokens(accessToken: string, refreshToken?: string): Promise<void>;
  clear(): Promise<void>;
};
