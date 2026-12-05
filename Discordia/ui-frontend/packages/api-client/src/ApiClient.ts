import type {LoginResponse, RefreshTokenRequest} from '@discordia/contracts';

import {
  ApiError,
  InvalidRefreshTokenError,
  TransientRefreshError,
} from './ApiError';
import {Endpoints, BASE} from './endpoints';
import type {TokenStore} from './TokenStore';

export type RequestOptions = {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE';
  body?: unknown;
  auth?: boolean;
  signal?: AbortSignal;
  /** Headers propios del endpoint, como `Idempotency-Key`. No pisan `Authorization`. */
  headers?: Record<string, string>;
};

export type DeviceSession = {
  accessToken: string;
  refresh: () => Promise<string>;
};

export type ApiClientOptions = {
  baseUrl: string;
  /** Origen de `/api/v1/auth/*` en web (cookie de sesión). Por defecto, `baseUrl`. */
  authBaseUrl?: string;
  tokenStore: TokenStore;
  onUnauthorized?: () => void;
  fetchFn?: typeof fetch;
  deviceSession?: () => DeviceSession | null;
};

const REFRESH_PATH = Endpoints.auth.refresh;

function throwIfAborted(signal?: AbortSignal): void {
  if (!signal?.aborted) return;
  if (signal.reason !== undefined) throw signal.reason;
  const error = new Error('The operation was aborted');
  error.name = 'AbortError';
  throw error;
}

export class ApiClient {
  private readonly baseUrl: string;
  private readonly authBaseUrl: string;
  private readonly tokenStore: TokenStore;
  private readonly onUnauthorized?: () => void;
  private readonly fetchFn: typeof fetch;
  private readonly deviceSession?: () => DeviceSession | null;
  private boundSession?: DeviceSession | null;
  private deviceRefresh?: {session: DeviceSession; promise: Promise<void>};

  private readonly refreshListeners = new Set<() => void>();
  private refreshPromise: Promise<void> | null = null;

  constructor(options: ApiClientOptions) {
    this.baseUrl = options.baseUrl;
    this.authBaseUrl = options.authBaseUrl ?? options.baseUrl;
    this.tokenStore = options.tokenStore;
    this.onUnauthorized = options.onUnauthorized;
    this.deviceSession = options.deviceSession;
    this.fetchFn = options.fetchFn ?? ((input, init) => fetch(input, init));
  }

  async request<T>(path: string, options: RequestOptions = {}): Promise<T> {
    const session = options.auth === false ? undefined : this.getSession();
    const data = await this.readBody<T>(
      await this.requestWithRetry(path, options, false, session),
    );
    this.requireCurrent(session);
    return data;
  }

  requestResponse(
    path: string,
    options: RequestOptions = {},
  ): Promise<Response> {
    const session = options.auth === false ? undefined : this.getSession();
    return this.requestWithRetry(path, options, false, session);
  }

  /**
   * Renueva la sesión con el refresh token (una sola promesa compartida entre
   * llamadas concurrentes). La usa el cliente de tiempo real cuando el WebSocket
   * se cierra con 4401: el access token venció y hay que reconectar con uno nuevo.
   */
  async refreshSession(): Promise<void> {
    return this.refreshAccessToken(this.getSession());
  }

  getAccessToken(): string | null {
    if (!this.deviceSession) return this.tokenStore.getAccessToken();
    const session = this.getSession();
    return this.deviceSession() === session
      ? (session?.accessToken ?? null)
      : null;
  }

  /** Repositories created for A keep A's scope even if they start more work after B is selected. */
  forCurrentDeviceSession(): ApiClient {
    if (!this.deviceSession) return this;
    const scoped = new ApiClient({
      baseUrl: this.baseUrl,
      authBaseUrl: this.authBaseUrl,
      tokenStore: this.tokenStore,
      fetchFn: this.fetchFn,
      deviceSession: this.deviceSession,
    });
    scoped.boundSession = this.getSession();
    return scoped;
  }

  private getSession(): DeviceSession | null | undefined {
    return this.boundSession === undefined
      ? this.deviceSession?.()
      : this.boundSession;
  }

  onSessionRefreshed(listener: () => void): () => void {
    this.refreshListeners.add(listener);
    return () => {
      this.refreshListeners.delete(listener);
    };
  }

  private async requestWithRetry(
    path: string,
    options: RequestOptions,
    retried: boolean,
    session?: DeviceSession | null,
  ): Promise<Response> {
    throwIfAborted(options.signal);
    const method = options.method ?? 'GET';
    const auth = options.auth ?? true;
    const body = options.body;

    const headers: Record<string, string> = {...options.headers};
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }

    if (auth) {
      this.requireCurrent(session);
      const accessToken =
        session === undefined
          ? this.tokenStore.getAccessToken()
          : session?.accessToken;
      if (accessToken) {
        headers.Authorization = `Bearer ${accessToken}`;
      }
    }

    const response = await this.send(path, {
      method,
      headers,
      ...(options.signal ? {signal: options.signal} : {}),
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });

    this.requireCurrent(session);
    if (response.status === 401 && auth && !retried && session !== null) {
      throwIfAborted(options.signal);
      try {
        await this.refreshAccessToken(session);
        return this.requestWithRetry(path, options, true, session);
      } catch (error) {
        if (error instanceof TransientRefreshError) {
          // Error transitorio en refresh: NO limpiar sesión, propagar para que el caller decida
          throw error;
        }
        if (error instanceof InvalidRefreshTokenError) {
          // Sesión ya limpiada en performRefresh, propagar
          throw error;
        }
        // Otros errores inesperados
        throw error;
      }
    }

    if (!response.ok) {
      const errorBody = await this.readBody(response);
      this.requireCurrent(session);
      throw new ApiError(response.status, errorBody);
    }

    return response;
  }

  private requireCurrent(session?: DeviceSession | null): void {
    if (session !== undefined && this.deviceSession?.() !== session) {
      const error = new Error('La sesión activa cambió');
      error.name = 'AbortError';
      throw error;
    }
  }

  private refreshAccessToken(session?: DeviceSession | null): Promise<void> {
    if (session === null) return Promise.resolve();
    if (session) return this.refreshDeviceSession(session);
    if (!this.refreshPromise) {
      this.refreshPromise = this.performRefresh()
        .then(refreshed => {
          if (refreshed) {
            for (const notify of this.refreshListeners) queueMicrotask(notify);
          }
        })
        .finally(() => {
          this.refreshPromise = null;
        });
    }
    return this.refreshPromise;
  }

  private refreshDeviceSession(session: DeviceSession): Promise<void> {
    this.requireCurrent(session);
    if (this.deviceRefresh?.session === session)
      return this.deviceRefresh.promise;

    const promise = session
      .refresh()
      .then(accessToken => {
        this.requireCurrent(session);
        session.accessToken = accessToken;
        for (const notify of this.refreshListeners) {
          queueMicrotask(() => {
            if (this.deviceSession?.() === session) notify();
          });
        }
      })
      .catch(error => {
        this.requireCurrent(session);
        throw error;
      })
      .finally(() => {
        if (this.deviceRefresh?.promise === promise)
          this.deviceRefresh = undefined;
      });
    this.deviceRefresh = {session, promise};
    return promise;
  }

  private async performRefresh(): Promise<boolean> {
    const refreshToken = await this.tokenStore.getRefreshToken();

    if (!refreshToken && !this.tokenStore.refreshTokenInCookie) {
      await this.tokenStore.clear();
      this.onUnauthorized?.();
      return false;
    }

    try {
      // En web no hay body: el refresh token viaja solo en la cookie HttpOnly.
      const body: RefreshTokenRequest | undefined = refreshToken
        ? {refreshToken}
        : undefined;
      const response = await this.send(REFRESH_PATH, {
        method: 'POST',
        headers: body ? {'Content-Type': 'application/json'} : {},
        body: body ? JSON.stringify(body) : undefined,
      });

      if (!response.ok) {
        // Diferenciar errores de autenticación (sesión inválida) de errores transitorios
        const responseBody = await this.readBody(response);
        const isAuthError =
          response.status === 400 ||
          response.status === 401 ||
          response.status === 403;

        if (isAuthError) {
          // Token de refresh inválido, vencido o revocado -> limpiar sesión
          await this.tokenStore.clear();
          this.onUnauthorized?.();
          throw new InvalidRefreshTokenError(response.status, responseBody);
        }

        // 5xx, 429, etc. -> error transitorio, NO limpiar sesión
        throw new TransientRefreshError(response.status, responseBody);
      }

      const data = (await this.readBody<LoginResponse>(
        response,
      )) as LoginResponse;
      await this.tokenStore.setTokens(data.accessToken, data.refreshToken);
      return true;
    } catch (error) {
      if (
        error instanceof InvalidRefreshTokenError ||
        error instanceof TransientRefreshError
      ) {
        // Re-lanzar nuestros errores tipados
        throw error;
      }

      // Error de red, timeout, abort, etc. -> error transitorio, NO limpiar sesión
      throw new TransientRefreshError('network', error);
    }
  }

  /**
   * En web, `/api/v1/auth/*` va al origen de auth con `credentials: 'include'` (para
   * que el navegador envíe y guarde la cookie HttpOnly) y con `X-Client: web`,
   * que le indica al gateway que use la cookie en lugar del body.
   */
  private send(
    path: string,
    init: RequestInit & {headers: Record<string, string>},
  ) {
    if (!this.tokenStore.refreshTokenInCookie || !path.startsWith(BASE.AUTH)) {
      return this.fetchFn(`${this.baseUrl}${path}`, init);
    }

    return this.fetchFn(`${this.authBaseUrl}${path}`, {
      ...init,
      headers: {...init.headers, 'X-Client': 'web'},
      credentials: 'include',
    });
  }

  private async readBody<T>(response: Response): Promise<T> {
    if (response.status === 204) {
      return undefined as T;
    }

    const text = await response.text();

    if (!text) {
      return undefined as T;
    }

    try {
      return JSON.parse(text) as T;
    } catch {
      return text as unknown as T;
    }
  }
}
