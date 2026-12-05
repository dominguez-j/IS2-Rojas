import {useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {useAuth} from '@discordia/auth';
import {ApiError, type ApiClient} from '@discordia/api-client';
import {
  changeAccountPushPause,
  syncAccountPush,
  type AccountPushAssociation,
  type AccountPushRepository,
  type PushDestination,
} from '../data/AccountPushRepository';
import {
  subscribeToDestinationChanges,
  useAccountPushDestination,
} from '../data/accountPushDestination';
import type {
  PushPauseSettings,
  PushRegistrationState,
} from './usePushRegistration';

export type AccountPushRepositoryFactory = (
  apiClient: ApiClient,
  username: string,
) => AccountPushRepository;

type Ready = {
  destination: PushDestination;
  association: AccountPushAssociation;
};
export type AccountPushSettings = PushPauseSettings & {
  registration: PushRegistrationState;
  simulated: boolean;
};

export function useAccountPushRegistration(
  createRepository: AccountPushRepositoryFactory | null,
  simulated = false,
): AccountPushSettings | null {
  const {apiClient, deviceAccounts, status, username} = useAuth();
  const readDestination = useAccountPushDestination();
  const usesAccountSwitcher = deviceAccounts !== undefined;
  const session = useMemo(
    () =>
      createRepository &&
      readDestination &&
      usesAccountSwitcher &&
      status === 'authenticated' &&
      username
        ? {apiClient, repository: createRepository(apiClient, username)}
        : null,
    [
      apiClient,
      createRepository,
      usesAccountSwitcher,
      readDestination,
      status,
      username,
    ],
  );
  const repository = session?.repository ?? null;
  type State = {
    owner: NonNullable<typeof repository>;
    status: PushRegistrationState['status'];
    ready?: Ready;
  };
  const [state, setState] = useState<State>();
  const [pendingOwner, setPendingOwner] = useState<typeof repository>(null);
  const lifetime = useRef<{
    owner: typeof repository;
    signal: AbortSignal;
  } | null>(null);
  const pending = useRef<Promise<void> | null>(null);
  const confirmed = useRef<string | null>(null);
  const current = state?.owner === repository ? state : undefined;

  const run = useCallback(
    (signal: AbortSignal, action: () => Promise<void>) => {
      if (!repository || signal.aborted || pending.current)
        return Promise.resolve();
      setPendingOwner(repository);
      const operation = action().finally(() => {
        if (pending.current === operation) {
          pending.current = null;
          if (!signal.aborted) setPendingOwner(null);
        }
      });
      pending.current = operation;
      return operation;
    },
    [repository],
  );

  const sync = useCallback(
    async (signal: AbortSignal, enable = false) => {
      if (!repository || !readDestination) return;
      // Un fallo en segundo plano (al abrir o volver a la app, al refrescar la sesión) no abre
      // el aviso: con el permiso ya concedido, insistir no lo arregla y el aviso reaparecía cada
      // vez que se cerraba. Solo "Activar" muestra el error; desde ajustes se puede reintentar.
      const failure = (
        previous: State | undefined,
      ): PushRegistrationState['status'] =>
        enable ||
        (previous?.owner === repository && previous.status === 'error')
          ? 'error'
          : 'dismissed';
      await run(signal, async () => {
        try {
          const read = await readDestination(signal, enable);
          if (signal.aborted) return;
          if (typeof read === 'string') {
            setState(previous => ({
              owner: repository,
              status:
                read === 'prompt' &&
                !enable &&
                previous?.owner === repository &&
                previous.status === 'dismissed'
                  ? 'dismissed'
                  : read,
            }));
            return;
          }
          let destination: PushDestination = read;
          const register = (target: PushDestination) =>
            syncAccountPush(
              repository,
              target,
              signal,
              Date.now(),
              !simulated && confirmed.current !== target.id,
            );
          let association: AccountPushAssociation | null;
          try {
            association = await register(destination);
          } catch (error) {
            // 409: NS ya tiene esta credencial en otro destino (p. ej. registrado con un gateway
            // anterior). Se reemplaza una sola vez por una credencial y un id nuevos.
            if (
              signal.aborted ||
              !(error instanceof ApiError) ||
              error.status !== 409
            )
              throw error;
            const replacement = await readDestination(signal, false, true);
            if (signal.aborted) return;
            if (typeof replacement === 'string') throw error;
            destination = replacement;
            association = await register(destination);
          }
          if (!signal.aborted && association)
            confirmed.current = destination.id;
          if (!signal.aborted)
            setState(previous => ({
              owner: repository,
              status: association ? 'enabled' : failure(previous),
              ready: association ? {destination, association} : undefined,
            }));
        } catch {
          if (!signal.aborted)
            setState(previous => ({
              owner: repository,
              status: failure(previous),
              ready:
                previous?.owner === repository ? previous.ready : undefined,
            }));
        }
      });
    },
    [readDestination, repository, run, simulated],
  );

  useEffect(() => {
    if (!session) return;
    const controller = new AbortController();
    confirmed.current = null;
    lifetime.current = {owner: repository, signal: controller.signal};
    const {signal} = controller;
    const resync = () => {
      // Los cambios físicos pueden llegar durante un registro. Leer de nuevo
      // al terminar para usar la última credencial de la plataforma.
      const queued = pending.current;
      if (queued)
        void queued.then(
          () => sync(signal),
          () => sync(signal),
        );
      else void sync(signal);
    };
    const unsubscribeDestination = subscribeToDestinationChanges(resync);
    const unsubscribeRefresh = session.apiClient.onSessionRefreshed(() => {
      if (!pending.current) void sync(signal);
    });
    void sync(signal);
    return () => {
      controller.abort();
      lifetime.current = null;
      pending.current = null;
      unsubscribeRefresh();
      unsubscribeDestination();
    };
  }, [repository, session, sync]);

  if (!repository) return null;
  const ready = current?.ready;
  return {
    registration: {
      status: current?.status ?? 'registering',
      enable: async () => {
        if (lifetime.current?.owner === repository)
          await sync(lifetime.current.signal, true);
      },
      dismiss: () =>
        setState(previous =>
          previous?.owner === repository
            ? {...previous, status: 'dismissed'}
            : previous,
        ),
    },
    paused: ready?.association.paused,
    busy: pendingOwner === repository,
    simulated,
    async setPaused(paused) {
      const signal =
        lifetime.current?.owner === repository
          ? lifetime.current.signal
          : undefined;
      if (!signal || !ready) return;
      await run(signal, async () => {
        try {
          const association = await changeAccountPushPause(
            repository,
            ready.destination,
            ready.association,
            paused,
            signal,
          );
          if (!signal.aborted)
            setState({
              owner: repository,
              status: association ? 'enabled' : 'error',
              ready: association ? {...ready, association} : undefined,
            });
        } catch (error) {
          if (!signal.aborted) throw error;
        }
      });
    },
  };
}
