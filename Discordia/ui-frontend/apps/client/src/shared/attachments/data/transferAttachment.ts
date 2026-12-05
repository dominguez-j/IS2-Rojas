import type {AttachmentReservation} from '@discordia/contracts';
import type {DocumentPickerAsset} from 'expo-document-picker';

import {putAttachment} from './putAttachment';

export type TransferOutcome =
  'uploaded' | 'verify' | 'retry' | 'expired' | 'denied' | 'cancelled';

const PUT_TIMEOUT_MS = 120_000;

export async function transferAttachment(
  reservation: AttachmentReservation,
  file: DocumentPickerAsset,
  signal: AbortSignal,
): Promise<TransferOutcome> {
  if (signal.aborted) return 'cancelled';

  const remaining = Date.parse(reservation.expiresAt) - Date.now();
  if (!Number.isFinite(remaining) || remaining <= 0) return 'expired';

  let url: URL;
  try {
    url = new URL(reservation.url);
  } catch {
    return 'denied';
  }
  if (
    reservation.method !== 'PUT' ||
    url.origin !== 'https://storage.googleapis.com' ||
    url.username ||
    url.password ||
    url.hash ||
    Object.keys(reservation.headers).some(name =>
      /^(authorization|proxy-authorization|cookie)$/i.test(name),
    )
  ) {
    return 'denied';
  }

  const request = new AbortController();
  const cancel = () => request.abort();
  signal.addEventListener('abort', cancel, {once: true});
  const timeout = setTimeout(cancel, Math.min(remaining, PUT_TIMEOUT_MS));
  try {
    const status = await putAttachment(reservation, file, request.signal);
    if (signal.aborted) return 'cancelled';
    if (status >= 200 && status < 300) return 'uploaded';
    if (status === 412) return 'verify';
    if (status === 401 || status === 403) {
      return Date.parse(reservation.expiresAt) <= Date.now()
        ? 'expired'
        : 'denied';
    }
    return status === 408 || status === 429 || status >= 500
      ? 'retry'
      : 'denied';
  } catch {
    if (signal.aborted) return 'cancelled';
    return Date.parse(reservation.expiresAt) <= Date.now()
      ? 'expired'
      : 'retry';
  } finally {
    clearTimeout(timeout);
    signal.removeEventListener('abort', cancel);
  }
}
