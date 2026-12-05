import {
  ApiError,
  Endpoints,
  InvalidRefreshTokenError,
  type ApiClient,
} from '@discordia/api-client';

export type RequestAttachmentDownload = (
  uploadId: string,
  signal: AbortSignal,
) => Promise<string>;

export async function requestAttachmentDownload(
  client: ApiClient,
  uploadId: string,
  signal: AbortSignal,
): Promise<string> {
  const grant = await client.request<unknown>(
    Endpoints.attachments.download(uploadId),
    {
      method: 'GET',
      auth: true,
      signal,
    },
  );
  if (
    !grant ||
    typeof grant !== 'object' ||
    !('url' in grant) ||
    typeof grant.url !== 'string' ||
    !('expires_in' in grant) ||
    typeof grant.expires_in !== 'number' ||
    !Number.isFinite(grant.expires_in) ||
    grant.expires_in <= 0
  ) {
    throw new Error('Respuesta de descarga inválida');
  }

  const signed = new URL(grant.url);
  if (
    signed.origin !== 'https://storage.googleapis.com' ||
    signed.username ||
    signed.password ||
    signed.hash
  ) {
    throw new Error('Origen de descarga inválido');
  }

  // Preservar la URL exacta que firmó FS, incluidos sus parámetros.
  return grant.url;
}

export function attachmentDownloadErrorMessage(error: unknown): string {
  if (
    error instanceof InvalidRefreshTokenError ||
    (error instanceof ApiError && error.status === 401)
  ) {
    return 'Iniciá sesión de nuevo para descargar el archivo.';
  }
  if (error instanceof ApiError) {
    const body = error.body;
    if (
      error.status === 409 &&
      body &&
      typeof body === 'object' &&
      'code' in body &&
      body.code === 'UPLOAD_PENDING'
    ) {
      return 'El archivo todavía no está disponible. Volvé a intentar en unos minutos.';
    }
    if (error.status === 403)
      return 'No tenés permiso para descargar este archivo.';
    if (
      error.status === 404 &&
      body &&
      typeof body === 'object' &&
      'code' in body &&
      body.code === 'NOT_FOUND'
    ) {
      return 'El archivo ya no está disponible.';
    }
  }
  return 'No se pudo iniciar la descarga. Volvé a intentar.';
}
