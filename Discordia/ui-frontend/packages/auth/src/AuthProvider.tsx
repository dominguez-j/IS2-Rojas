import {useCallback, useEffect, useMemo, useState} from 'react';
import {
  ApiClient,
  ApiError,
  Endpoints,
  InvalidRefreshTokenError,
  TransientRefreshError,
} from '@discordia/api-client';
import type {DeviceSession, TokenStore} from '@discordia/api-client';
import {
  getApiBaseUrl,
  getAuthBaseUrl,
  isDeviceAccountSwitcherEnabled,
} from '@discordia/config';
import {
  DevicePinNotConfiguredError,
  EmailAlreadyExistsError,
  FederatedProviderUnavailableError,
  InvalidCredentialsError,
  InvalidTwoFactorCodeError,
  PinLockedError,
  TwoFactorChallengeExpiredError,
  USERNAME_ALLOWED_CHARS_REGEX,
  USERNAME_MAX_LENGTH,
  USERNAME_MIN_LENGTH,
  USERNAME_START_REGEX,
  UsernameAlreadyExistsError,
} from '@discordia/contracts';
import type {
  ConfigureDevicePinRequest,
  DeviceAccessResponse,
  DevicePinResponse,
  GoogleLoginRequest,
  LoginResponse,
  PinLoginRequest,
  ProblemDetail,
  TwoFactorChallengeResponse,
  TwoFactorLoginRequest,
  TwoFactorLoginResponse,
} from '@discordia/contracts';

import {AuthContext} from './AuthContext';
import {deviceInstallationStorage} from './deviceInstallationStorage';
import type {DeviceInstallationStore} from './deviceInstallationStorage';
import {deviceAccountError, useDeviceAccounts} from './useDeviceAccounts';
import type {
  AuthContextValue,
  AuthStatus,
  ConfigureDevicePinInput,
  SignInResult,
  SignUpInput,
  TwoFactorLoginOutcome,
} from './AuthContext';
import type {DevicePinStore} from './devicePinStorage';
import {devicePinStorage as defaultDevicePinStorage} from './devicePinStorage';
import {tokenStorage as defaultTokenStorage} from './tokenStorage';
import type {UsernameStore} from './usernameStorage';
import {usernameStorage as defaultUsernameStorage} from './usernameStorage';
import {resolveUsernameFromAccessToken} from './usernameResolution';

/** Respuestas del gateway que indican que no pudo validar contra Google. */
const PROVIDER_UNAVAILABLE_STATUSES = new Set([502, 503, 504]);

export type AuthProviderProps = {
  children: React.ReactNode;
  tokenStore?: TokenStore;
  usernameStore?: UsernameStore;
  devicePinStore?: DevicePinStore;
  apiClient?: ApiClient;
  deviceStore?: DeviceInstallationStore;
  accountSwitcherEnabled?: boolean;
  fetchFn?: typeof fetch;
};

/**
 * El backend acepta `identifier` como email, username o UUID para loguearse
 * (`VerifyIdentityService`), y `LoginResponse` no devuelve el username. Para
 * poder pedir `GET/PATCH /users/profiles/{username}` del perfil propio se
 * guarda el `identifier` como username cuando cumple el formato; con email o
 * Google, se busca el perfil por el subject del access token (el gateway pone
 * ahí el username). El username se toma de la respuesta autenticada del
 * gateway, no del claim no verificado.
 */
function looksLikeEmail(identifier: string): boolean {
  return /\S+@\S+\.\S+/.test(identifier);
}

function isTwoFactorChallenge(
  response: LoginResponse | DeviceAccessResponse | TwoFactorChallengeResponse,
): response is TwoFactorChallengeResponse {
  return 'twoFactorRequired' in response && response.twoFactorRequired === true;
}

/**
 * Login que pasó la contraseña y espera el segundo factor. Vive solo en
 * memoria: si se recarga la app, se vuelve a pedir la contraseña.
 */
type PendingTwoFactor = {
  challengeToken: string;
  identifier: string;
  intent?: number;
  expectedUsername?: string;
};

function looksLikeUsername(identifier: string): boolean {
  const username = identifier.trim();
  return (
    username.length >= USERNAME_MIN_LENGTH &&
    username.length <= USERNAME_MAX_LENGTH &&
    USERNAME_ALLOWED_CHARS_REGEX.test(username) &&
    USERNAME_START_REGEX.test(username)
  );
}

function checkDeviceAuthenticationError(
  error: unknown,
  intent: number | undefined,
  assertIntent: (intent: number) => void,
): void {
  if (intent === undefined) return;
  assertIntent(intent);
  const mapped = deviceAccountError(error);
  if (mapped !== error) throw mapped;
}

function createDeviceSession() {
  let active: DeviceSession | null = null;
  return {
    read: () => active,
    write: (session: DeviceSession | null) => {
      active = session;
    },
  };
}

export function AuthProvider({
  children,
  tokenStore,
  usernameStore,
  devicePinStore,
  apiClient,
  deviceStore = deviceInstallationStorage,
  accountSwitcherEnabled = isDeviceAccountSwitcherEnabled(),
  fetchFn,
}: AuthProviderProps) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [username, setUsername] = useState<string | null>(null);
  const [accountClient, setAccountClient] = useState<ApiClient>();
  const [deviceSessionRevision, setDeviceSessionRevision] = useState(0);
  const [hasDevicePin, setHasDevicePin] = useState(false);
  const [pendingTwoFactor, setPendingTwoFactor] =
    useState<PendingTwoFactor | null>(null);
  // Caducidad de la sesión: se prende cuando el refresh/access token deja de
  // servir habiendo tenido sesión, y se apaga con un login o logout explícito.
  const [sessionExpired, setSessionExpired] = useState(false);
  const devicePins = devicePinStore ?? defaultDevicePinStorage;
  const store = tokenStore ?? defaultTokenStorage;
  const usernames = usernameStore ?? defaultUsernameStorage;

  const [{client, deviceSession}] = useState(() => {
    const session = createDeviceSession();
    return {
      deviceSession: session,
      client:
        apiClient ??
        new ApiClient({
          baseUrl: getApiBaseUrl(),
          authBaseUrl: getAuthBaseUrl(),
          tokenStore: store,
          fetchFn,
          deviceSession: accountSwitcherEnabled ? session.read : undefined,
          onUnauthorized: () => {
            setSessionExpired(true);
            setStatus('unauthenticated');
          },
        }),
    };
  });

  const onDeviceAccount = useCallback(
    (account: string) => {
      setAccountClient(client.forCurrentDeviceSession());
      setDeviceSessionRevision(revision => revision + 1);
      setPendingTwoFactor(null);
      setUsername(account);
      setSessionExpired(false);
      setStatus('authenticated');
    },
    [client],
  );
  const onDeviceSignedOut = useCallback((expired: boolean) => {
    setAccountClient(undefined);
    setPendingTwoFactor(null);
    setUsername(null);
    setSessionExpired(expired);
    setStatus('unauthenticated');
  }, []);
  const device = useDeviceAccounts({
    enabled: accountSwitcherEnabled,
    web: !!store.refreshTokenInCookie,
    client,
    storage: deviceStore,
    session: deviceSession,
    onAccount: onDeviceAccount,
    onSignedOut: onDeviceSignedOut,
  });

  useEffect(() => {
    if (accountSwitcherEnabled) return;
    let cancelled = false;

    const bootstrap = async () => {
      if (store.isSignedOut?.()) {
        setStatus('unauthenticated');
        return;
      }
      const refreshToken = await store.getRefreshToken();

      if (cancelled) {
        return;
      }

      // En web el refresh token está en una cookie HttpOnly invisible para JS:
      // siempre se intenta el refresh y el gateway decide si hay sesión.
      if (!refreshToken && !store.refreshTokenInCookie) {
        setStatus('unauthenticated');
        return;
      }

      try {
        const response = await client.request<LoginResponse>(
          Endpoints.auth.refresh,
          {
            method: 'POST',
            body: refreshToken ? {refreshToken} : undefined,
            auth: false,
          },
        );

        if (cancelled) {
          return;
        }

        await store.setTokens(response.accessToken, response.refreshToken);
        const savedUsername = await usernames.getUsername();
        let resolvedUsername = savedUsername;
        // Solo resolver el username si no tenemos uno guardado.
        // Evita una llamada duplicada a GET /users/profiles/{subject} en cada carga.
        if (!savedUsername) {
          try {
            resolvedUsername =
              (await resolveUsernameFromAccessToken(
                client,
                response.accessToken,
              )) ?? savedUsername;
          } catch {
            // A profile lookup failure must not invalidate a valid refreshed session.
          }
        }
        setUsername(resolvedUsername);
        if (resolvedUsername && resolvedUsername !== savedUsername) {
          await usernames.setUsername(resolvedUsername);
        }
        setStatus('authenticated');
      } catch (error) {
        if (!cancelled) {
          // Solo limpiar sesión si el refresh token es inválido (400, 401, 403).
          // En errores transitorios (red, 5xx, 429) NO limpiar: mantener tokens para reintentar.
          if (error instanceof InvalidRefreshTokenError) {
            await store.clear();
            await usernames.clear();
            setSessionExpired(true);
            setStatus('unauthenticated');
          } else if (error instanceof TransientRefreshError) {
            // Error transitorio: no autenticar pero mantener tokens para reintentar
            setStatus('unauthenticated');
          } else {
            // Otros errores inesperados: limpiar por seguridad
            await store.clear();
            await usernames.clear();
            setSessionExpired(true);
            setStatus('unauthenticated');
          }
        }
      }
    };

    void bootstrap();

    return () => {
      cancelled = true;
    };
  }, [client, store, usernames, accountSwitcherEnabled]);

  useEffect(() => {
    if (!devicePins.isSupported) {
      return;
    }
    let cancelled = false;
    devicePins
      .getCredentials()
      .then(credentials => {
        if (!cancelled) {
          setHasDevicePin(credentials !== null);
        }
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [devicePins]);

  const rememberUsernameFromToken = useCallback(
    async (accessToken: string) => {
      let resolvedUsername: string | null = null;
      try {
        resolvedUsername = await resolveUsernameFromAccessToken(
          client,
          accessToken,
        );
      } catch {
        await usernames.clear();
      }
      if (resolvedUsername) {
        await usernames.setUsername(resolvedUsername);
      } else {
        await usernames.clear();
      }
      setUsername(resolvedUsername);
    },
    [client, usernames],
  );

  const completePasswordSignIn = useCallback(
    async (response: LoginResponse, identifier: string) => {
      await store.setTokens(response.accessToken, response.refreshToken);
      if (!looksLikeEmail(identifier) && looksLikeUsername(identifier)) {
        const normalizedUsername = identifier.trim().toLowerCase();
        await usernames.setUsername(normalizedUsername);
        setUsername(normalizedUsername);
      } else {
        await rememberUsernameFromToken(response.accessToken);
      }
      setStatus('authenticated');
      setSessionExpired(false);
    },
    [store, usernames, rememberUsernameFromToken],
  );

  const signIn = useCallback(
    async (
      identifier: string,
      password: string,
      expectedUsername?: string,
    ): Promise<SignInResult> => {
      const intent = accountSwitcherEnabled ? device.beginIntent() : undefined;
      try {
        const options = {
          method: 'POST' as const,
          body: {identifier, password},
          auth: false,
        };
        if (accountSwitcherEnabled && !expectedUsername)
          await device.ensureInstallation();
        if (intent !== undefined) device.assertIntent(intent);
        const response = accountSwitcherEnabled
          ? await device.request<
              DeviceAccessResponse | TwoFactorChallengeResponse
            >(Endpoints.deviceAuth.login(expectedUsername), options)
          : await client.request<LoginResponse | TwoFactorChallengeResponse>(
              Endpoints.auth.login,
              options,
            );
        if (intent !== undefined) device.assertIntent(intent);
        if (isTwoFactorChallenge(response)) {
          setPendingTwoFactor({
            challengeToken: response.challengeToken,
            identifier,
            intent,
            expectedUsername,
          });
          return 'two-factor-required';
        }
        setPendingTwoFactor(null);
        if (accountSwitcherEnabled && 'username' in response)
          device.activate(response, expectedUsername);
        else if (!accountSwitcherEnabled)
          await completePasswordSignIn(response as LoginResponse, identifier);
        else throw new Error('Gateway no devolvió la cuenta');
        return 'authenticated';
      } catch (error) {
        checkDeviceAuthenticationError(error, intent, device.assertIntent);
        if (
          error instanceof ApiError &&
          (error.status === 400 || error.status === 401 || error.status === 422)
        ) {
          throw new InvalidCredentialsError();
        }
        throw error;
      }
    },
    [client, completePasswordSignIn, accountSwitcherEnabled, device],
  );

  const verifyTwoFactor = useCallback(
    async (code: string): Promise<TwoFactorLoginOutcome> => {
      if (!pendingTwoFactor) {
        throw new TwoFactorChallengeExpiredError();
      }
      const intent = pendingTwoFactor.intent;
      if (intent !== undefined) device.assertIntent(intent);
      let response: TwoFactorLoginResponse | DeviceAccessResponse;
      try {
        const body: TwoFactorLoginRequest = {
          challengeToken: pendingTwoFactor.challengeToken,
          code,
        };
        const options = {method: 'POST' as const, body, auth: false};
        response = accountSwitcherEnabled
          ? await device.request<DeviceAccessResponse>(
              Endpoints.deviceAuth.twoFactor,
              options,
            )
          : await client.request<TwoFactorLoginResponse>(
              Endpoints.auth.twoFactor,
              options,
            );
      } catch (error) {
        checkDeviceAuthenticationError(error, intent, device.assertIntent);
        if (error instanceof ApiError) {
          if (error.status === 400 || error.status === 422) {
            throw new InvalidTwoFactorCodeError();
          }
          if (error.status === 401) {
            setPendingTwoFactor(null);
            const reason = (error.body as {error?: string} | undefined)?.error;
            throw new TwoFactorChallengeExpiredError(
              reason === 'two_factor_attempts_exceeded',
            );
          }
        }
        throw error;
      }
      if (intent !== undefined) device.assertIntent(intent);
      setPendingTwoFactor(null);
      if (accountSwitcherEnabled && 'username' in response)
        device.activate(response, pendingTwoFactor.expectedUsername);
      else if (!accountSwitcherEnabled)
        await completePasswordSignIn(
          response as LoginResponse,
          pendingTwoFactor.identifier,
        );
      else throw new Error('Gateway no devolvió la cuenta');
      return {
        recoveryCodeUsed: response.recoveryCodeUsed ?? false,
        remainingRecoveryCodes: response.remainingRecoveryCodes ?? 0,
      };
    },
    [
      client,
      completePasswordSignIn,
      pendingTwoFactor,
      accountSwitcherEnabled,
      device,
    ],
  );

  const {beginIntent} = device;
  const cancelTwoFactor = useCallback(() => {
    if (accountSwitcherEnabled) beginIntent();
    setPendingTwoFactor(null);
  }, [accountSwitcherEnabled, beginIntent]);

  const removeDeviceAccount = useCallback(
    (account: string) =>
      device.removeAssociation(account, account === username),
    [device, username],
  );

  const signInWithGoogle = useCallback(
    async (idToken: string, expectedUsername?: string) => {
      const intent = accountSwitcherEnabled ? device.beginIntent() : undefined;
      try {
        const body: GoogleLoginRequest = {idToken};
        if (intent !== undefined) {
          if (!expectedUsername) await device.ensureInstallation();
          device.assertIntent(intent);
          const access = await device.request<DeviceAccessResponse>(
            Endpoints.deviceAuth.google(expectedUsername),
            {method: 'POST', body},
          );
          device.assertIntent(intent);
          device.activate(access, expectedUsername);
          return;
        }
        const response = await client.request<LoginResponse>(
          Endpoints.auth.google,
          {
            method: 'POST',
            body,
            auth: false,
          },
        );
        await store.setTokens(response.accessToken, response.refreshToken);
        await rememberUsernameFromToken(response.accessToken);
        setStatus('authenticated');
        setSessionExpired(false);
      } catch (error) {
        checkDeviceAuthenticationError(error, intent, device.assertIntent);
        if (error instanceof ApiError) {
          if (PROVIDER_UNAVAILABLE_STATUSES.has(error.status)) {
            throw new FederatedProviderUnavailableError();
          }
          if (error.status === 400 || error.status === 401) {
            throw new InvalidCredentialsError();
          }
        }
        throw error;
      }
    },
    [client, store, rememberUsernameFromToken, accountSwitcherEnabled, device],
  );

  const signInWithPin = useCallback(
    async (pin: string, expectedUsername?: string) => {
      const intent = accountSwitcherEnabled ? device.beginIntent() : undefined;
      const credentials = await devicePins.getCredentials();
      if (!credentials) {
        throw new DevicePinNotConfiguredError();
      }
      try {
        const body: PinLoginRequest = {...credentials, pin};
        if (intent !== undefined) {
          if (!expectedUsername) await device.ensureInstallation();
          device.assertIntent(intent);
          const access = await device.request<DeviceAccessResponse>(
            Endpoints.deviceAuth.pin(expectedUsername),
            {method: 'POST', body},
          );
          device.assertIntent(intent);
          device.activate(access, expectedUsername);
          return;
        }
        const response = await client.request<LoginResponse>(
          Endpoints.auth.pinLogin,
          {
            method: 'POST',
            body,
            auth: false,
          },
        );
        await store.setTokens(response.accessToken, response.refreshToken);
        await rememberUsernameFromToken(response.accessToken);
        setStatus('authenticated');
        setSessionExpired(false);
      } catch (error) {
        checkDeviceAuthenticationError(error, intent, device.assertIntent);
        if (error instanceof ApiError) {
          if (error.status === 423) {
            throw new PinLockedError();
          }
          if (
            error.status === 400 ||
            error.status === 401 ||
            error.status === 422
          ) {
            throw new InvalidCredentialsError();
          }
        }
        throw error;
      }
    },
    [
      client,
      store,
      devicePins,
      rememberUsernameFromToken,
      accountSwitcherEnabled,
      device,
    ],
  );

  const configureDevicePin = useCallback(
    async ({pin, password, twoFactorCode}: ConfigureDevicePinInput) => {
      const body: ConfigureDevicePinRequest = {
        deviceId: await devicePins.getOrCreateDeviceId(),
        pin,
        password,
        twoFactorCode: twoFactorCode ?? null,
      };
      const response = await client.request<DevicePinResponse>(
        Endpoints.users.devicePins,
        {
          method: 'POST',
          body,
        },
      );
      await devicePins.saveCredentials(response);
      setHasDevicePin(true);
    },
    [client, devicePins],
  );

  const signUp = useCallback(
    async (input: SignUpInput) => {
      try {
        await client.request(Endpoints.users.register, {
          method: 'POST',
          body: {
            email: input.email,
            username: input.username,
            password: input.password,
          },
          auth: false,
        });
      } catch (error) {
        if (error instanceof ApiError && error.status === 409) {
          const detail =
            (error.body as ProblemDetail | undefined)?.detail ?? '';

          if (/email/i.test(detail)) {
            throw new EmailAlreadyExistsError();
          }

          if (/username/i.test(detail)) {
            throw new UsernameAlreadyExistsError();
          }
        }
        throw error;
      }
    },
    [client],
  );

  const signOut = useCallback(async () => {
    if (accountSwitcherEnabled) {
      if (username) await device.remove(username);
      return;
    }
    let timeout: ReturnType<typeof setTimeout> | undefined;
    try {
      const refreshToken = await store.getRefreshToken().catch(() => null);
      await Promise.race([
        client.request<void>(Endpoints.auth.logout, {
          method: 'POST',
          body: refreshToken ? {refreshToken} : undefined,
          auth: false,
        }),
        new Promise<void>((_, reject) => {
          timeout = setTimeout(() => reject(new Error('Logout timeout')), 3000);
        }),
      ]);
    } catch {
      // El logout del gateway es best-effort: si rechaza el token (401) o la
      // red falla, igual se limpia la sesión local para que el usuario salga.
    } finally {
      if (timeout) clearTimeout(timeout);
      setUsername(null);
      setSessionExpired(false);
      setStatus('unauthenticated');
      await Promise.allSettled([store.clear(), usernames.clear()]);
    }
  }, [client, store, usernames, accountSwitcherEnabled, username, device]);

  const forgotPassword = useCallback(
    async (email: string) => {
      await client.request(Endpoints.users.forgotPassword, {
        method: 'POST',
        body: {email},
        auth: false,
      });
    },
    [client],
  );

  const recoverPassword = useCallback(
    async (token: string, newPassword: string) => {
      await client.request(Endpoints.users.recoverPassword, {
        method: 'POST',
        body: {token, newPassword},
        auth: false,
      });
    },
    [client],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      sessionExpired,
      username,
      signIn,
      verifyTwoFactor,
      twoFactorPending: pendingTwoFactor !== null,
      cancelTwoFactor,
      signInWithGoogle,
      signInWithPin,
      configureDevicePin,
      devicePinSupported: devicePins.isSupported,
      hasDevicePin,
      signUp,
      signOut,
      forgotPassword,
      recoverPassword,
      apiClient: accountClient ?? client,
      deviceAccounts: accountSwitcherEnabled ? device.state : undefined,
      deviceSessionRevision: accountSwitcherEnabled
        ? deviceSessionRevision
        : undefined,
      selectDeviceAccount: accountSwitcherEnabled ? device.select : undefined,
      refreshDeviceAccounts: accountSwitcherEnabled ? device.reload : undefined,
      removeDeviceAccount: accountSwitcherEnabled
        ? removeDeviceAccount
        : undefined,
    }),
    [
      status,
      sessionExpired,
      username,
      signIn,
      verifyTwoFactor,
      pendingTwoFactor,
      cancelTwoFactor,
      signInWithGoogle,
      signInWithPin,
      configureDevicePin,
      devicePins.isSupported,
      hasDevicePin,
      signUp,
      signOut,
      forgotPassword,
      recoverPassword,
      client,
      accountClient,
      accountSwitcherEnabled,
      device.state,
      deviceSessionRevision,
      device.select,
      device.reload,
      removeDeviceAccount,
    ],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
