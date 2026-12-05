import {ApiError, Endpoints, type ApiClient} from '@discordia/api-client';

export type Installation = {id: string; etag?: string; expiresAt?: string};
export type InstallationLease = {
  etag: string;
  expiresAt: string;
  paused: boolean;
  active: boolean;
};

type InstallationDependencies = {
  read(): Promise<Installation | null>;
  write(installation: Installation): Promise<void>;
  newId(): string;
  get(id: string, signal: AbortSignal): Promise<InstallationLease | null>;
  put(
    id: string,
    token: string,
    etag: string | undefined,
    signal: AbortSignal,
  ): Promise<string>;
};

const RENEWAL_WINDOW_MS = 24 * 60 * 60 * 1000;

export function needsInstallationRenewal(
  expiresAt?: string,
  now = Date.now(),
): boolean {
  const expires = expiresAt ? Date.parse(expiresAt) : NaN;
  return !Number.isFinite(expires) || expires - now <= RENEWAL_WINDOW_MS;
}

export async function registerInstallation(
  dependencies: InstallationDependencies,
  token: string,
  signal: AbortSignal,
  force = false,
): Promise<void> {
  if (signal.aborted) return;
  const saved = await dependencies.read();
  if (
    signal.aborted ||
    (!force && saved && !needsInstallationRenewal(saved.expiresAt))
  )
    return;
  const installation = saved ?? {id: dependencies.newId()};
  const {id, etag} = installation;
  if (!saved) await dependencies.write(installation);
  if (signal.aborted) return;

  let version: string;
  try {
    version = await dependencies.put(id, token, etag, signal);
  } catch (error) {
    if (signal.aborted || !(error instanceof ApiError) || error.status !== 412)
      throw error;
    // Recover the current version without abandoning the installation or its pause.
    const lease = await dependencies.get(id, signal);
    if (signal.aborted) return;
    version = await dependencies.put(id, token, lease?.etag, signal);
  }
  if (signal.aborted) return;
  // Keep the confirmed ETag even if reading the authoritative expiration fails.
  await dependencies.write({id, etag: version});
  const lease = await dependencies.get(id, signal);
  if (!signal.aborted && lease) {
    await dependencies.write({
      id,
      etag: lease.etag,
      expiresAt: lease.active ? lease.expiresAt : undefined,
    });
  }
}

export async function getInstallationLease(
  api: ApiClient,
  id: string,
  signal: AbortSignal,
): Promise<InstallationLease | null> {
  try {
    const response = await api.requestResponse(
      Endpoints.notifications.installation(id),
      {signal},
    );
    const etag = response.headers.get('ETag');
    if (!etag) throw new Error('NS no devolvió el ETag de la instalación');
    return {...(await response.json()), etag};
  } catch (error) {
    // Older NS releases only implement PUT and DELETE on this route.
    if (
      error instanceof ApiError &&
      (error.status === 404 || error.status === 405)
    )
      return null;
    throw error;
  }
}
