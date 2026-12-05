import type {AttachmentReservation} from '@discordia/contracts';
import type {DocumentPickerAsset} from 'expo-document-picker';
import {File} from 'expo-file-system';
import {fetch} from 'expo/fetch';

/** Expo lee el archivo de caché como cuerpo binario sin convertirlo a base64. */
export async function putAttachment(
  reservation: AttachmentReservation,
  asset: DocumentPickerAsset,
  signal: AbortSignal,
): Promise<number> {
  const response = await fetch(reservation.url, {
    method: reservation.method,
    headers: reservation.headers,
    body: new File(asset.uri),
    credentials: 'omit',
    redirect: 'error',
    signal,
  });
  return response.status;
}
