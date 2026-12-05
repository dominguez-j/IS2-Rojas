import {useContext, useEffect, useRef, useState} from 'react';
import {Pressable, View} from 'react-native';
import {useAuth} from '@discordia/auth';
import {isAndroidPushEnabled} from '@discordia/config';
import {Text, spacing, useToast} from '@discordia/design-system';
import {
  readAndroidPushPause,
  setAndroidPushPause,
  syncAndroidInstallation,
} from '../data/androidPushRegistration.android';

import {
  AccountPushPause,
  AccountPushSettingsContext,
} from './AccountPushSettings';

export function PushInstallationPause() {
  const {apiClient, status, username, deviceAccounts} = useAuth();
  const settings = useContext(AccountPushSettingsContext);
  if (status !== 'authenticated' || !isAndroidPushEnabled()) return null;
  if (
    deviceAccounts !== undefined ||
    (settings && settings.registration.status !== 'enabled')
  )
    return <AccountPushPause />;
  return <InstallationPause key={username} apiClient={apiClient} />;
}

function InstallationPause({
  apiClient,
}: {
  apiClient: ReturnType<typeof useAuth>['apiClient'];
}) {
  const {showToast} = useToast();
  const request = useRef<AbortController | null>(null);
  const [installation, setInstallation] =
    useState<Awaited<ReturnType<typeof readAndroidPushPause>>>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    request.current = controller;
    void readAndroidPushPause(apiClient, controller.signal)
      .then(value => {
        if (!controller.signal.aborted) setInstallation(value);
      })
      .catch(() => {});
    return () => controller.abort();
  }, [apiClient]);

  if (!installation) return null;
  const label = installation.paused
    ? 'Reactivar notificaciones en este dispositivo'
    : 'Pausar notificaciones en este dispositivo';

  const toggle = async () => {
    const controller = request.current;
    if (busy || !controller || controller.signal.aborted) return;
    const paused = !installation.paused;
    setBusy(true);
    try {
      const etag = await setAndroidPushPause(
        apiClient,
        installation,
        paused,
        controller.signal,
      );
      if (controller.signal.aborted) return;
      setInstallation({...installation, etag, paused});
      if (!paused) {
        void syncAndroidInstallation(
          apiClient,
          controller.signal,
          undefined,
          true,
        ).catch(() => {
          if (!controller.signal.aborted) {
            showToast({
              message: 'No se pudo renovar el registro de notificaciones.',
            });
          }
        });
      }
    } catch {
      if (controller.signal.aborted) return;
      showToast({
        message:
          'No se pudo confirmar el cambio de notificaciones. Intentá de nuevo.',
      });
      try {
        const current = await readAndroidPushPause(
          apiClient,
          controller.signal,
        );
        if (!controller.signal.aborted) setInstallation(current);
      } catch {
        // Keep the last confirmed state when NS is unavailable.
      }
    } finally {
      if (!controller.signal.aborted) setBusy(false);
    }
  };

  return (
    <View style={{marginTop: spacing.md}}>
      <Pressable
        accessibilityRole="button"
        accessibilityState={{disabled: busy, busy}}
        disabled={busy}
        onPress={() => void toggle()}
        style={{paddingVertical: spacing.sm}}>
        <Text>{label}</Text>
      </Pressable>
    </View>
  );
}
