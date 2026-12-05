import {useEffect, useRef, useState} from 'react';
import {AppState} from 'react-native';
import * as Notifications from 'expo-notifications';

import {useAuth} from '@discordia/auth';
import {isAndroidPushEnabled} from '@discordia/config';
import {
  expoProjectId,
  syncAndroidInstallation,
} from '../data/androidPushRegistration.android';
import type {PushRegistrationState} from './usePushRegistration';

export function usePushRegistration(): PushRegistrationState {
  const {status, apiClient, username, deviceAccounts} = useAuth();
  const account =
    deviceAccounts === undefined &&
    status === 'authenticated' &&
    isAndroidPushEnabled() &&
    expoProjectId()
      ? username
      : null;
  const [registration, setRegistration] = useState<{
    account: string;
    status: PushRegistrationState['status'];
  }>();
  const enable = useRef<(() => Promise<void>) | null>(null);

  useEffect(() => {
    if (!account) return;
    const controller = new AbortController();
    const {signal} = controller;
    let inFlight: Promise<void> | undefined;
    let enabling: Promise<void> | undefined;

    const sync = (
      token?: Notifications.DevicePushToken,
      reconcile = false,
      askPermission = false,
    ): Promise<void> => {
      if (signal.aborted) return Promise.resolve();
      if (inFlight)
        return token || askPermission
          ? inFlight.then(() => sync(token, reconcile, askPermission))
          : inFlight;

      if (askPermission) setRegistration({account, status: 'registering'});
      inFlight = syncAndroidInstallation(
        apiClient,
        signal,
        token,
        reconcile,
        askPermission,
      )
        .then(
          result => {
            if (signal.aborted) return;
            setRegistration(previous => ({
              account,
              status:
                result === 'prompt' &&
                (askPermission ||
                  (previous?.account === account &&
                    previous.status === 'dismissed'))
                  ? 'dismissed'
                  : result,
            }));
          },
          () => {
            if (!signal.aborted)
              setRegistration(previous =>
                previous?.account === account && previous.status === 'dismissed'
                  ? previous
                  : {account, status: 'error'},
              );
          },
        )
        .finally(() => {
          inFlight = undefined;
        });
      return inFlight;
    };

    enable.current = () => {
      enabling ??= sync(undefined, true, true).finally(() => {
        enabling = undefined;
      });
      return enabling;
    };
    void sync(undefined, true);
    const unsubscribeRefresh = apiClient.onSessionRefreshed(() => {
      void sync();
    });
    const appState = AppState.addEventListener('change', state => {
      if (state === 'active') void sync();
    });
    const token = Notifications.addPushTokenListener(value => {
      void sync(value);
    });
    return () => {
      controller.abort();
      enable.current = null;
      unsubscribeRefresh();
      appState.remove();
      token.remove();
    };
  }, [account, apiClient]);

  return {
    status: !account
      ? 'unsupported'
      : registration?.account === account
        ? registration.status
        : 'registering',
    enable: async () => {
      await enable.current?.();
    },
    dismiss: () => {
      if (account) setRegistration({account, status: 'dismissed'});
    },
  };
}
