import {useCallback, useEffect, useRef, useState} from 'react';

import {useAuth} from '@discordia/auth';
import {getWebPushConfig} from '@discordia/config';

import {
  isPromptSnoozed,
  readWebPushPause,
  setWebPushPause,
  snoozePrompt,
  supportsWebPush,
  syncWebPushInstallation,
} from '../data/webPushRegistration.web';
import type {PushRegistrationState} from './usePushRegistration';

type Status = PushRegistrationState['status'];

/**
 * Registro Web Push de la cuenta en este navegador. Al restaurar la sesión renueva en silencio
 * la instalación si el permiso ya estaba concedido; si el navegador todavía no decidió, queda en
 * `prompt` para que la app ofrezca activarlas (el permiso se pide recién con un gesto del usuario).
 *
 * El estado se guarda junto con el usuario al que corresponde: al cambiar de cuenta se descarta
 * en el render, sin effects que lo reseteen.
 */
export function usePushRegistration(): PushRegistrationState {
  const {status: authStatus, apiClient, username, deviceAccounts} = useAuth();
  const {enabled, publicKey} = getWebPushConfig();
  const account =
    !deviceAccounts &&
    authStatus === 'authenticated' &&
    username &&
    enabled &&
    publicKey &&
    supportsWebPush()
      ? username
      : null;
  const [state, setState] = useState<{
    account: string | null;
    status: Status;
    paused?: boolean;
    changingPause?: boolean;
  }>({
    account: null,
    status: 'registering',
  });
  const controller = useRef<AbortController | null>(null);

  // Cada intento cancela el anterior: solo el último puede escribir el estado.
  const begin = useCallback(() => {
    controller.current?.abort();
    const next = new AbortController();
    controller.current = next;
    return next.signal;
  }, []);

  const settle = useCallback(
    async (
      owner: string,
      signal: AbortSignal,
      result: 'enabled' | 'prompt' | 'denied' | 'error',
    ) => {
      const paused =
        result === 'enabled' && !signal.aborted
          ? await readWebPushPause(apiClient, owner, signal).catch(
              () => undefined,
            )
          : undefined;
      if (signal.aborted) return;
      setState({
        account: owner,
        paused,
        status:
          result === 'prompt' && isPromptSnoozed(owner) ? 'dismissed' : result,
      });
    },
    [apiClient],
  );

  // Al restaurar la sesión solo se renueva lo que el navegador ya permitió; no se pide permiso.
  useEffect(() => {
    if (!account || !publicKey) return;
    const sync = (reconcile: boolean) => {
      // Refresh can happen inside the in-flight registration's HTTP request.
      if (
        !reconcile &&
        controller.current &&
        !controller.current.signal.aborted
      )
        return;
      const signal = begin();
      void syncWebPushInstallation(
        apiClient,
        account,
        publicKey,
        signal,
        false,
        reconcile,
      )
        .then(
          result => settle(account, signal, result),
          () => settle(account, signal, 'error'),
        )
        .finally(() => {
          if (controller.current?.signal === signal) controller.current = null;
        });
    };
    sync(true);
    const unsubscribe = apiClient.onSessionRefreshed(() => sync(false));
    return () => {
      unsubscribe();
      controller.current?.abort();
      controller.current = null;
    };
  }, [account, apiClient, publicKey, begin, settle]);

  const enable = useCallback(async () => {
    if (!account || !publicKey) return;
    const signal = begin();
    setState({account, status: 'registering'});
    try {
      await settle(
        account,
        signal,
        await syncWebPushInstallation(
          apiClient,
          account,
          publicKey,
          signal,
          true,
        ),
      );
    } catch {
      await settle(account, signal, 'error');
    } finally {
      if (controller.current?.signal === signal) controller.current = null;
    }
  }, [account, apiClient, publicKey, begin, settle]);

  const status: Status = !account
    ? 'unsupported'
    : state.account === account
      ? state.status
      : 'registering';

  const dismiss = useCallback(() => {
    if (!account) return;
    // "Ahora no" se recuerda un tiempo; cerrar un error solo lo oculta hasta recargar.
    if (status === 'prompt') snoozePrompt(account);
    setState({account, status: 'dismissed'});
  }, [account, status]);

  const setPaused = useCallback(
    async (paused: boolean) => {
      if (!account || controller.current?.signal.aborted === false) return;
      const signal = begin();
      setState(previous => ({...previous, changingPause: true}));
      try {
        await setWebPushPause(apiClient, account, paused, signal);
        if (!signal.aborted) setState(previous => ({...previous, paused}));
        if (!signal.aborted && !paused && publicKey)
          await syncWebPushInstallation(
            apiClient,
            account,
            publicKey,
            signal,
            false,
            true,
          );
      } catch (error) {
        if (!signal.aborted) throw error;
      } finally {
        if (controller.current?.signal === signal) controller.current = null;
        if (!signal.aborted)
          setState(previous => ({...previous, changingPause: false}));
      }
    },
    [account, apiClient, begin, publicKey],
  );

  return {
    status,
    enable,
    dismiss,
    pauseSettings: account
      ? {
          paused: state.account === account ? state.paused : undefined,
          busy:
            status === 'registering' ||
            (state.account === account && Boolean(state.changingPause)),
          setPaused,
        }
      : undefined,
  };
}
