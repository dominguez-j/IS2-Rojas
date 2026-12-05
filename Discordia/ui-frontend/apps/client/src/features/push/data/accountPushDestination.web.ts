import {useCallback} from 'react';
import {
  getApiBaseUrl,
  getEnvironment,
  getWebPushConfig,
} from '@discordia/config';
import {
  discardWebPushSubscription,
  readWebPushTransport,
  supportsWebPush,
} from './webPushRegistration.web';
import type {ReadPushDestination} from './accountPushDestination';

let pending: ReturnType<typeof readWebPushTransport> | undefined;

export function subscribeToDestinationChanges(sync: () => void) {
  const visible = () => {
    if (document.visibilityState === 'visible') sync();
  };
  document.addEventListener('visibilitychange', visible);
  return () => document.removeEventListener('visibilitychange', visible);
}

export function useAccountPushDestination(): ReadPushDestination | null {
  const {enabled, publicKey} = getWebPushConfig();
  const read = useCallback<ReadPushDestination>(
    async (signal, enable, replace = false) => {
      if (!publicKey || signal.aborted) return 'denied';
      const key = `discordia.account-push.${getEnvironment()}.${encodeURIComponent(getApiBaseUrl())}`;
      if (replace) {
        // Se espera la lectura en curso para no dar de baja una suscripción a medio crear.
        await pending?.catch(() => undefined);
        if (signal.aborted) return 'denied';
        await discardWebPushSubscription();
        localStorage.removeItem(key);
      }
      // La suscripción física pertenece al navegador, incluso si cambia la cuenta
      // mientras está abierta la solicitud de permiso.
      if (!pending) {
        pending = readWebPushTransport(publicKey, enable).finally(() => {
          pending = undefined;
        });
      }
      const result = await pending;
      if (typeof result === 'string') return result;
      if (signal.aborted) return 'denied';
      const getId = () => {
        let id = localStorage.getItem(key);
        if (!id) {
          id = crypto.randomUUID();
          localStorage.setItem(key, id);
        }
        return id;
      };
      const id = navigator.locks
        ? await navigator.locks.request(key, getId)
        : getId();
      return {
        id,
        platform: 'web',
        token: JSON.stringify(result.subscription.toJSON()),
      };
    },
    [publicKey],
  );
  return enabled && publicKey && supportsWebPush() ? read : null;
}
