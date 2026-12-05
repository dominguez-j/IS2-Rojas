import {useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {ApiError, Endpoints} from '@discordia/api-client';
import {DeviceAccountError} from '@discordia/contracts';
import type {
  ApiClient,
  DeviceSession,
  RequestOptions,
} from '@discordia/api-client';
import type {
  DeviceAccessResponse,
  DeviceAccount,
  DeviceAccountsResponse,
} from '@discordia/contracts';
import type {
  DeviceInstallation,
  DeviceInstallationStore,
} from './deviceInstallationStorage';

export type DeviceAccountsState = {
  availability: 'loading' | 'ready' | 'missing' | 'unavailable';
  accountLimit: number | null;
  accounts: DeviceAccount[];
};

const empty: DeviceAccountsState = {
  availability: 'loading',
  accountLimit: null,
  accounts: [],
};

const STARTUP_REQUEST_TIMEOUT_MS = 6_000;

export function deviceAccountError(error: unknown): unknown {
  const code = errorCode(error);
  if (code === 'account_limit_reached') {
    const limit =
      error instanceof ApiError
        ? (error.body as {accountLimit?: number})?.accountLimit
        : undefined;
    return new DeviceAccountError(
      code,
      limit
        ? `El límite es de ${limit} cuentas. Quitá una para agregar otra.`
        : 'Quitá una cuenta para agregar otra.',
    );
  }
  const labels: Record<string, string> = {
    account_identity_mismatch: 'Iniciá sesión con la cuenta que seleccionaste.',
    account_not_linked: 'Esa cuenta ya no está guardada en esta instalación.',
    account_removing: 'Gateway todavía está quitando esta cuenta.',
    device_session_required:
      'La instalación venció. Volvé al selector para continuar.',
    device_auth_unavailable:
      'Gateway no pudo completar la operación. Intentá de nuevo.',
  };
  return code && labels[code]
    ? new DeviceAccountError(code, labels[code])
    : error;
}

function errorCode(error: unknown): string | undefined {
  return error instanceof ApiError
    ? (error.body as {error?: string} | undefined)?.error
    : undefined;
}

type Options = {
  enabled: boolean;
  web: boolean;
  client: ApiClient;
  storage: DeviceInstallationStore;
  session: {
    read: () => DeviceSession | null;
    write: (value: DeviceSession | null) => void;
  };
  onAccount: (username: string) => void;
  onSignedOut: (expired: boolean) => void;
};

export function useDeviceAccounts({
  enabled,
  web,
  client,
  storage,
  session,
  onAccount,
  onSignedOut,
}: Options) {
  const [state, setState] = useState<DeviceAccountsState>(empty);
  const stored = useRef<DeviceInstallation>({});
  const write = useRef(Promise.resolve());
  const creating = useRef<Promise<void> | null>(null);
  const intentRef = useRef(0);
  const revisionRef = useRef(0);

  const beginIntent = useCallback(() => ++intentRef.current, []);
  const assertIntent = useCallback((intent: number) => {
    if (intentRef.current !== intent) {
      const error = new Error('La selección de cuenta cambió');
      error.name = 'AbortError';
      throw error;
    }
  }, []);

  const persist = useCallback(
    (installation: DeviceInstallation) => {
      stored.current = installation;
      const operation = write.current
        .catch(() => undefined)
        .then(() => storage.write(installation));
      write.current = operation;
      return operation;
    },
    [storage],
  );

  const request = useCallback(
    <T>(path: string, options: RequestOptions = {}) =>
      client.request<T>(path, {
        ...options,
        auth: false,
        headers: {
          'X-Client': web ? 'web' : 'native',
          ...(!web && stored.current.credential
            ? {'X-Discordia-Device-Session': stored.current.credential}
            : {}),
        },
      }),
    [client, web],
  );

  const requestWithStartupTimeout = useCallback(
    <T>(path: string) => {
      const controller = new AbortController();
      const timeout = setTimeout(
        () => controller.abort(),
        STARTUP_REQUEST_TIMEOUT_MS,
      );
      return request<T>(path, {signal: controller.signal}).finally(() =>
        clearTimeout(timeout),
      );
    },
    [request],
  );

  const applyList = useCallback(
    ({accounts, accountLimit}: DeviceAccountsResponse) => {
      setState({availability: 'ready', accountLimit, accounts});
    },
    [],
  );

  const handleFailure = useCallback(
    (error: unknown, username?: string): boolean => {
      revisionRef.current += 1;
      switch (errorCode(error)) {
        case 'device_session_required':
          void persist({}).catch(() => undefined);
          setState({...empty, availability: 'missing'});
          return true;
        case 'reauth_required':
        case 'account_removing': {
          const sessionState =
            errorCode(error) === 'account_removing'
              ? 'removing'
              : 'reauth_required';
          setState(previous => ({
            ...previous,
            accounts: previous.accounts.map(account =>
              account.username === username
                ? {...account, sessionState}
                : account,
            ),
          }));
          return true;
        }
        case 'account_not_linked':
          setState(previous => ({
            ...previous,
            accounts: previous.accounts.filter(
              account => account.username !== username,
            ),
          }));
          return true;
        default:
          setState(previous => ({...previous, availability: 'unavailable'}));
          return false;
      }
    },
    [persist],
  );

  const refreshAccount = useCallback(
    async (username: string) => {
      const response = await request<DeviceAccessResponse>(
        Endpoints.deviceAuth.refresh(username),
        {method: 'POST'},
      );
      if (response.username !== username)
        throw new Error('Gateway devolvió otra cuenta');
      return response;
    },
    [request],
  );

  const activate = useCallback(
    (
      {username, accessToken}: DeviceAccessResponse,
      expectedUsername?: string,
    ) => {
      if (expectedUsername && username !== expectedUsername) {
        throw new DeviceAccountError(
          'account_identity_mismatch',
          'Gateway devolvió una cuenta distinta de la seleccionada.',
        );
      }
      const active: DeviceSession = {
        accessToken,
        refresh: async () => {
          try {
            return (await refreshAccount(username)).accessToken;
          } catch (error) {
            if (session.read() === active && handleFailure(error, username)) {
              session.write(null);
              onSignedOut(true);
            }
            throw error;
          }
        },
      };
      revisionRef.current += 1;
      session.write(active);
      void persist({...stored.current, lastUsername: username}).catch(
        () => undefined,
      );
      setState(previous => ({
        ...previous,
        availability: 'ready',
        accounts: [
          ...previous.accounts.filter(account => account.username !== username),
          {username, sessionState: 'ready' as const},
        ].sort((left, right) => left.username.localeCompare(right.username)),
      }));
      onAccount(username);
    },
    [handleFailure, onAccount, onSignedOut, persist, refreshAccount, session],
  );

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    const restore = async () => {
      let candidate: string | undefined;
      try {
        const installation = await storage.read();
        if (cancelled) return;
        stored.current = installation;
        if (!web && !installation.credential) {
          setState({...empty, availability: 'missing'});
          onSignedOut(false);
          return;
        }
        const list = await requestWithStartupTimeout<DeviceAccountsResponse>(
          Endpoints.deviceAuth.accounts,
        );
        if (cancelled) return;
        applyList(list);
        candidate = installation.lastUsername;
        const account = list.accounts.find(row => row.username === candidate);
        if (account?.sessionState === 'ready') {
          const access = await refreshAccount(account.username);
          if (!cancelled) activate(access);
        } else {
          onSignedOut(account?.sessionState === 'reauth_required');
        }
      } catch (error) {
        if (!cancelled) {
          handleFailure(error, candidate);
          onSignedOut(errorCode(error) === 'reauth_required');
        }
      }
    };
    void restore();
    return () => {
      cancelled = true;
    };
  }, [
    activate,
    applyList,
    enabled,
    handleFailure,
    onSignedOut,
    refreshAccount,
    requestWithStartupTimeout,
    storage,
    web,
  ]);

  const ensureInstallation = useCallback(async () => {
    if (state.availability === 'ready') return;
    if (!creating.current) {
      creating.current = request<DeviceAccountsResponse>(
        Endpoints.deviceAuth.create,
        {method: 'POST'},
      )
        .then(async list => {
          if (!web && list.deviceCredential)
            await persist({credential: list.deviceCredential});
          if (!web && !stored.current.credential)
            throw new Error(
              'Gateway no devolvió una credencial de instalación',
            );
          revisionRef.current += 1;
          applyList(list);
        })
        .catch(error => {
          handleFailure(error);
          throw error;
        })
        .finally(() => {
          creating.current = null;
        });
    }
    return creating.current;
  }, [applyList, handleFailure, persist, request, state.availability, web]);

  const remove = useCallback(
    async (username: string) => {
      const active = session.read();
      try {
        await request(Endpoints.deviceAuth.remove(username), {
          method: 'DELETE',
        });
        if (session.read() === active) {
          setState(previous => ({
            ...previous,
            accounts: previous.accounts.filter(
              account => account.username !== username,
            ),
          }));
        }
      } catch (error) {
        if (session.read() === active) handleFailure(error, username);
      } finally {
        if (session.read() === active) {
          session.write(null);
          void persist({...stored.current, lastUsername: undefined}).catch(
            () => undefined,
          );
          onSignedOut(false);
        }
      }
    },
    [handleFailure, onSignedOut, persist, request, session],
  );

  const select = useCallback(
    async (username: string) => {
      const intent = beginIntent();
      const account = state.accounts.find(row => row.username === username);
      if (!account)
        throw new DeviceAccountError(
          'account_not_linked',
          'La cuenta ya no está vinculada.',
        );
      if (account.sessionState === 'removing')
        throw new DeviceAccountError(
          'account_removing',
          'Gateway todavía está quitando esta cuenta.',
        );
      if (account.sessionState === 'reauth_required')
        return 'reauth-required' as const;
      try {
        const access = await refreshAccount(username);
        assertIntent(intent);
        activate(access);
        return 'authenticated' as const;
      } catch (error) {
        assertIntent(intent);
        handleFailure(error, username);
        if (errorCode(error) === 'reauth_required')
          return 'reauth-required' as const;
        throw deviceAccountError(error);
      }
    },
    [
      activate,
      assertIntent,
      beginIntent,
      handleFailure,
      refreshAccount,
      state.accounts,
    ],
  );

  const reload = useCallback(async () => {
    const revision = ++revisionRef.current;
    try {
      const list = await requestWithStartupTimeout<DeviceAccountsResponse>(
        Endpoints.deviceAuth.accounts,
      );
      if (revisionRef.current === revision) applyList(list);
    } catch (error) {
      if (revisionRef.current === revision) handleFailure(error);
      throw deviceAccountError(error);
    }
  }, [applyList, handleFailure, requestWithStartupTimeout]);

  const removeAssociation = useCallback(
    async (username: string, isActive: boolean) => {
      const active = session.read();
      revisionRef.current += 1;
      if (isActive) beginIntent();
      try {
        await request(Endpoints.deviceAuth.remove(username), {
          method: 'DELETE',
        });
      } catch (error) {
        handleFailure(error, username);
        throw deviceAccountError(error);
      }
      revisionRef.current += 1;
      setState(previous => ({
        ...previous,
        accounts: previous.accounts.filter(
          account => account.username !== username,
        ),
      }));
      if (isActive && active === session.read()) {
        session.write(null);
        void persist({...stored.current, lastUsername: undefined}).catch(
          () => undefined,
        );
        onSignedOut(false);
      }
    },
    [beginIntent, handleFailure, onSignedOut, persist, request, session],
  );

  return useMemo(
    () => ({
      state,
      ensureInstallation,
      request,
      activate,
      remove,
      beginIntent,
      assertIntent,
      select,
      reload,
      removeAssociation,
    }),
    [
      state,
      ensureInstallation,
      request,
      activate,
      remove,
      beginIntent,
      assertIntent,
      select,
      reload,
      removeAssociation,
    ],
  );
}
