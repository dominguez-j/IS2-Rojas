import {useCallback} from 'react';
import {AppState} from 'react-native';
import * as Notifications from 'expo-notifications';
import {
  getApiBaseUrl,
  getEnvironment,
  isAndroidPushEnabled,
} from '@discordia/config';
import {randomUUID} from 'expo-crypto';
import * as SecureStore from 'expo-secure-store';
import {
  expoProjectId,
  readAndroidPushTransport,
} from './androidPushRegistration.android';
import type {
  DestinationResult,
  ReadPushDestination,
} from './accountPushDestination';

let pending: ReturnType<ReadPushDestination> | undefined;

let deviceToken: Notifications.DevicePushToken | undefined;

export function subscribeToDestinationChanges(sync: () => void) {
  const app = AppState.addEventListener('change', state => {
    if (state === 'active') sync();
  });
  const token = Notifications.addPushTokenListener(value => {
    deviceToken = value;
    sync();
  });
  return () => {
    app.remove();
    token.remove();
  };
}

export function useAccountPushDestination(): ReadPushDestination | null {
  const projectId = expoProjectId();
  const read = useCallback<ReadPushDestination>(
    async (signal, enable) => {
      if (!projectId || signal.aborted) return 'denied';
      // El permiso del sistema es compartido por las cuentas del dispositivo.
      if (!pending) {
        pending = (async (): Promise<DestinationResult> => {
          const result = await readAndroidPushTransport(
            projectId,
            enable,
            deviceToken,
          );
          if (result === 'prompt' && enable) return 'dismissed';
          if (typeof result !== 'object') return result;
          const key =
            `discordia.account-push.${getEnvironment()}.${projectId}.${encodeURIComponent(getApiBaseUrl())}`.replace(
              /%/g,
              '_',
            );
          let id = await SecureStore.getItemAsync(key);
          if (!id) {
            id = randomUUID();
            await SecureStore.setItemAsync(key, id);
          }
          return {id, platform: 'android' as const, token: result.token};
        })().finally(() => {
          pending = undefined;
        });
      }
      const result = await pending;
      return signal.aborted ? 'denied' : result;
    },
    [projectId],
  );
  return isAndroidPushEnabled() && projectId ? read : null;
}
