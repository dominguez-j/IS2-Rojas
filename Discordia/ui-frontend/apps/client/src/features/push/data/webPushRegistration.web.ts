import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';
import {getApiBaseUrl} from '@discordia/config';

import {
  getInstallationLease,
  needsInstallationRenewal,
  registerInstallation,
  type Installation,
} from './registerInstallation';

export function decodeApplicationServerKey(
  value: string,
): Uint8Array<ArrayBuffer> {
  const normalized = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = normalized.padEnd(Math.ceil(normalized.length / 4) * 4, '=');
  const raw = atob(padded);
  const bytes = new Uint8Array(new ArrayBuffer(raw.length));
  for (let index = 0; index < raw.length; index += 1)
    bytes[index] = raw.charCodeAt(index);
  return bytes;
}

function storageKey(username: string): string {
  return `discordia.web-push.${username}.${encodeURIComponent(getApiBaseUrl())}`;
}

/** Fuera del navegador (export estático en Node) no hay `navigator` ni `window`. */
export function supportsWebPush(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    typeof window !== 'undefined' &&
    'serviceWorker' in navigator &&
    'PushManager' in window &&
    'Notification' in window
  );
}

/** Tras "Ahora no" no se vuelve a ofrecer durante este tiempo. */
export const PROMPT_SNOOZE_MS = 30 * 24 * 60 * 60 * 1000;

function promptKey(username: string): string {
  return `discordia.web-push-prompt.${username}`;
}

export function isPromptSnoozed(username: string, now = Date.now()): boolean {
  try {
    const until = Number(localStorage.getItem(promptKey(username)));
    return Number.isFinite(until) && until > now;
  } catch {
    // Sin almacenamiento (p. ej. navegación privada estricta) se vuelve a ofrecer.
    return false;
  }
}

export function snoozePrompt(username: string, now = Date.now()): void {
  try {
    localStorage.setItem(promptKey(username), String(now + PROMPT_SNOOZE_MS));
  } catch {
    // Sin almacenamiento el aviso queda cerrado solo hasta recargar.
  }
}

async function webPushPermission(requestPermission: boolean) {
  if (!supportsWebPush()) return 'denied';
  return Notification.permission === 'default' && requestPermission
    ? Notification.requestPermission()
    : Notification.permission;
}

async function readWebPushSubscription(publicKey: string) {
  const registration = await navigator.serviceWorker.register(
    '/push-service-worker.js',
  );
  const existing = await registration.pushManager.getSubscription();
  const subscription =
    existing ??
    (await registration.pushManager.subscribe({
      userVisibleOnly: true,
      applicationServerKey: decodeApplicationServerKey(publicKey),
    }));
  return {subscription, createdSubscription: !existing};
}

/** Da de baja la suscripción física del navegador para que la próxima lectura cree otra. */
export async function discardWebPushSubscription(): Promise<void> {
  if (!supportsWebPush()) return;
  const registration = await navigator.serviceWorker.register(
    '/push-service-worker.js',
  );
  await (await registration.pushManager.getSubscription())?.unsubscribe();
}

export async function readWebPushTransport(publicKey: string, enable: boolean) {
  const permission = await webPushPermission(enable);
  if (permission === 'default') return 'prompt';
  if (permission !== 'granted') return 'denied';
  return readWebPushSubscription(publicKey);
}

function readInstallation(key: string): Installation | null {
  const saved = localStorage.getItem(key);
  if (!saved) return null;
  try {
    return JSON.parse(saved) as Installation;
  } catch {
    localStorage.removeItem(key);
    return null;
  }
}

export async function readWebPushPause(
  api: ApiClient,
  username: string,
  signal: AbortSignal,
): Promise<boolean | undefined> {
  const installation = readInstallation(storageKey(username));
  if (!installation || signal.aborted) return;
  const lease = await getInstallationLease(api, installation.id, signal);
  return typeof lease?.paused === 'boolean' ? lease.paused : undefined;
}

export async function setWebPushPause(
  api: ApiClient,
  username: string,
  paused: boolean,
  signal: AbortSignal,
): Promise<void> {
  const key = storageKey(username);
  const installation = readInstallation(key);
  if (signal.aborted) return;
  if (!installation) throw new Error('No hay una instalación web registrada');
  const {id} = installation;
  const path = Endpoints.notifications.installation(id);

  for (let attempt = 0; attempt < 2; attempt++) {
    const lease = await getInstallationLease(api, id, signal);
    if (signal.aborted) return;
    const current = readInstallation(key);
    if (!lease || current?.id !== id)
      throw new Error('La instalación web dejó de estar disponible');
    if (lease.paused === paused) return;

    try {
      const response = await api.requestResponse(path, {
        method: 'PATCH',
        body: {paused},
        headers: {'If-Match': lease.etag},
        signal,
      });
      if (signal.aborted) return;
      const etag = response.headers.get('ETag');
      if (!etag)
        throw new Error('NS no devolvió el ETag de la instalación web');
      const saved = readInstallation(key);
      if (saved?.id === id && saved.etag === current.etag)
        localStorage.setItem(key, JSON.stringify({...saved, etag}));
      return;
    } catch (error) {
      if (attempt !== 0 || !(error instanceof ApiError) || error.status !== 412)
        throw error;
    }
  }
}

export async function syncWebPushInstallation(
  api: ApiClient,
  username: string,
  publicKey: string,
  signal: AbortSignal,
  requestPermission: boolean,
  reconcile = false,
): Promise<'enabled' | 'prompt' | 'denied'> {
  const permission = await webPushPermission(requestPermission);
  if (permission === 'default') return 'prompt';
  if (permission !== 'granted' || signal.aborted) return 'denied';

  const key = storageKey(username);
  const stored = readInstallation(key);
  const force = reconcile || requestPermission;
  if (!force && stored && !needsInstallationRenewal(stored.expiresAt))
    return 'enabled';

  const {subscription, createdSubscription} =
    await readWebPushSubscription(publicKey);
  if (signal.aborted) return 'enabled';
  const token = JSON.stringify(subscription.toJSON());
  await registerInstallation(
    {
      async read() {
        return stored;
      },
      get(id, requestSignal) {
        return getInstallationLease(api, id, requestSignal);
      },
      async write(value) {
        localStorage.setItem(key, JSON.stringify(value));
      },
      newId: () => crypto.randomUUID(),
      async put(id, value, etag, requestSignal) {
        const response = await api.requestResponse(
          Endpoints.notifications.installation(id),
          {
            method: 'PUT',
            body: {platform: 'web', provider: 'webpush', token: value},
            headers: etag ? {'If-Match': etag} : undefined,
            signal: requestSignal,
          },
        );
        const version = response.headers.get('ETag');
        if (!version)
          throw new Error('NS no devolvió el ETag de la instalación web');
        return version;
      },
    },
    token,
    signal,
    force || createdSubscription,
  );
  return 'enabled';
}
