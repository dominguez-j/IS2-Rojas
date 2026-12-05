import {ApiError} from '@discordia/api-client';
import {needsInstallationRenewal} from './registerInstallation';

export type PushDestination = {
  id: string;
  platform: 'web' | 'android';
  token: string;
};

export type AccountPushAssociation = {
  etag: string;
  expiresAt: string;
  paused: boolean;
};

// El adaptador se vincula a la sesión activa. NS obtiene la cuenta de GW.
export interface AccountPushRepository {
  ensureDestination(
    destination: PushDestination,
    signal: AbortSignal,
  ): Promise<void>;
  read(id: string, signal: AbortSignal): Promise<AccountPushAssociation | null>;
  renew(
    id: string,
    etag: string | undefined,
    signal: AbortSignal,
  ): Promise<AccountPushAssociation>;
  setPaused(
    id: string,
    etag: string,
    paused: boolean,
    signal: AbortSignal,
  ): Promise<AccountPushAssociation>;
}

async function reconcile(
  repository: AccountPushRepository,
  id: string,
  current: AccountPushAssociation | null,
  signal: AbortSignal,
  update: (
    association: AccountPushAssociation | null,
  ) => Promise<AccountPushAssociation | null>,
) {
  if (signal.aborted) return null;
  try {
    return await update(current);
  } catch (error) {
    if (signal.aborted || !(error instanceof ApiError) || error.status !== 412)
      throw error;
    const latest = await repository.read(id, signal);
    return signal.aborted ? null : update(latest);
  }
}

export async function syncAccountPush(
  repository: AccountPushRepository,
  destination: PushDestination,
  signal: AbortSignal,
  now = Date.now(),
  confirmSession = false,
): Promise<AccountPushAssociation | null> {
  if (signal.aborted) return null;
  await repository.ensureDestination(destination, signal);
  if (signal.aborted) return null;
  const current = await repository.read(destination.id, signal);
  const result = await reconcile(
    repository,
    destination.id,
    current,
    signal,
    association =>
      confirmSession ||
      (!association?.paused &&
        needsInstallationRenewal(association?.expiresAt, now))
        ? repository.renew(destination.id, association?.etag, signal)
        : Promise.resolve(association),
  );
  return signal.aborted ? null : result;
}

export async function changeAccountPushPause(
  repository: AccountPushRepository,
  destination: PushDestination,
  current: AccountPushAssociation,
  paused: boolean,
  signal: AbortSignal,
): Promise<AccountPushAssociation | null> {
  const id = destination.id;
  const result = await reconcile(
    repository,
    id,
    current,
    signal,
    association =>
      association && association.paused !== paused
        ? repository.setPaused(id, association.etag, paused, signal)
        : Promise.resolve(association),
  );
  if (
    signal.aborted ||
    paused ||
    !result ||
    !needsInstallationRenewal(result.expiresAt)
  )
    return signal.aborted ? null : result;
  return syncAccountPush(repository, destination, signal);
}
