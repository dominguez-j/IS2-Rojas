import type {DocumentPickerAsset} from 'expo-document-picker';

import type {AttachmentReservation} from '@discordia/contracts';

/** El navegador envía el File elegido sin buffering extra ni credenciales de sesión. */
export async function putAttachment(
  reservation: AttachmentReservation,
  asset: DocumentPickerAsset,
  signal: AbortSignal,
): Promise<number> {
  if (!asset.file) throw new Error('El archivo local ya no está disponible');
  const response = await fetch(reservation.url, {
    method: reservation.method,
    headers: reservation.headers,
    body: asset.file,
    credentials: 'omit',
    redirect: 'error',
    signal,
  });
  return response.status;
}
