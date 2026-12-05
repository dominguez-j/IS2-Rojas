import {Endpoints, type ApiClient} from '@discordia/api-client';
import {getApiBaseUrl} from '@discordia/config';
import Constants from 'expo-constants';
import {randomUUID} from 'expo-crypto';
import * as Notifications from 'expo-notifications';
import * as SecureStore from 'expo-secure-store';

import {
  getInstallationLease,
  needsInstallationRenewal,
  registerInstallation,
  type Installation,
} from './registerInstallation';

let pending: Promise<void> = Promise.resolve();
type InstallationStatus = 'enabled' | 'prompt' | 'denied' | 'unsupported';

function installationStorageKey(projectId: string): string {
  return `discordia.push.${projectId}.${encodeURIComponent(getApiBaseUrl())}`.replace(
    /%/g,
    '_',
  );
}

export function expoProjectId(): string | undefined {
  const id =
    Constants.easConfig?.projectId ??
    Constants.expoConfig?.extra?.eas?.projectId;
  return typeof id === 'string' && id ? id : undefined;
}

async function readInstallation(key: string): Promise<Installation | null> {
  const saved = await SecureStore.getItemAsync(key);
  return saved ? JSON.parse(saved) : null;
}

export async function readAndroidPushPause(
  api: ApiClient,
  signal: AbortSignal,
) {
  const projectId = expoProjectId();
  if (!projectId) return null;
  const record = await readInstallation(installationStorageKey(projectId));
  if (!record || signal.aborted) return null;
  const lease = await getInstallationLease(api, record.id, signal);
  return lease ? {id: record.id, etag: lease.etag, paused: lease.paused} : null;
}

export function setAndroidPushPause(
  api: ApiClient,
  installation: {id: string; etag: string},
  paused: boolean,
  signal: AbortSignal,
): Promise<string> {
  const change = pending.then(async () => {
    const response = await api.requestResponse(
      Endpoints.notifications.installation(installation.id),
      {
        method: 'PATCH',
        body: {paused},
        headers: {'If-Match': installation.etag},
        signal,
      },
    );
    const version = response.headers.get('ETag');
    if (!version) throw new Error('NS no devolvió el ETag de la instalación');
    const projectId = expoProjectId();
    if (projectId) {
      const key = installationStorageKey(projectId);
      // Use the acknowledged version for the next registration or account switch.
      const saved = await readInstallation(key);
      if (saved?.id === installation.id) {
        await SecureStore.setItemAsync(
          key,
          JSON.stringify({...saved, etag: version}),
        );
      }
    }
    return version;
  });
  pending = change.then(
    () => {},
    () => {},
  );
  return change;
}

export async function readAndroidPushTransport(
  projectId: string,
  enable: boolean,
  devicePushToken?: Notifications.DevicePushToken,
  signal?: AbortSignal,
) {
  await Notifications.setNotificationChannelAsync('default', {
    name: 'Mensajes',
    importance: Notifications.AndroidImportance.DEFAULT,
  });
  let permissions = await Notifications.getPermissionsAsync();
  if (
    !permissions.granted &&
    permissions.canAskAgain &&
    enable &&
    !signal?.aborted
  ) {
    permissions = await Notifications.requestPermissionsAsync();
  }
  if (signal?.aborted) return 'denied';
  if (!permissions.granted)
    return permissions.canAskAgain ? 'prompt' : 'denied';
  if (
    devicePushToken &&
    (devicePushToken.type !== 'android' ||
      typeof devicePushToken.data !== 'string' ||
      !devicePushToken.data)
  )
    return 'denied';
  const token = await Notifications.getExpoPushTokenAsync({
    projectId,
    ...(devicePushToken ? {devicePushToken} : {}),
  });
  return !signal?.aborted && token.data ? {token: token.data} : 'denied';
}

export function syncAndroidInstallation(
  api: ApiClient,
  signal: AbortSignal,
  devicePushToken?: Notifications.DevicePushToken,
  reconcile = false,
  enable = false,
): Promise<InstallationStatus> {
  const sync = pending.then<InstallationStatus>(async () => {
    if (signal.aborted) return 'unsupported';
    const projectId = expoProjectId();
    if (!projectId) return 'unsupported';
    const storageKey = installationStorageKey(projectId);
    const record = await readInstallation(storageKey);
    const force = reconcile || enable || Boolean(devicePushToken);
    if (signal.aborted) return 'unsupported';
    if (!force && record && !needsInstallationRenewal(record.expiresAt)) {
      const permission = await Notifications.getPermissionsAsync();
      return permission.granted
        ? 'enabled'
        : permission.canAskAgain
          ? 'prompt'
          : 'denied';
    }
    const transport = await readAndroidPushTransport(
      projectId,
      enable,
      devicePushToken,
      signal,
    );
    if (typeof transport !== 'object') return transport;
    if (signal.aborted) return 'unsupported';
    await registerInstallation(
      {
        async read() {
          return record;
        },
        get(id, requestSignal) {
          return getInstallationLease(api, id, requestSignal);
        },
        async write(record) {
          await SecureStore.setItemAsync(storageKey, JSON.stringify(record));
        },
        newId: randomUUID,
        async put(id, value, etag, requestSignal) {
          const response = await api.requestResponse(
            Endpoints.notifications.installation(id),
            {
              method: 'PUT',
              body: {platform: 'android', provider: 'expo', token: value},
              headers: etag ? {'If-Match': etag} : undefined,
              signal: requestSignal,
            },
          );
          const version = response.headers.get('ETag');
          if (!version)
            throw new Error('NS no devolvió el ETag de la instalación');
          return version;
        },
      },
      transport.token,
      signal,
      force,
    );
    return 'enabled';
  });
  pending = sync.then(
    () => {},
    () => {},
  );
  return sync;
}
