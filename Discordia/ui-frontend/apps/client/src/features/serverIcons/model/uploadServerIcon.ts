import {ServerIconError} from './ServerIconModel';
import type {ServerIconImage} from './ServerIconModel';
import type {ServerIconRepository} from './ServerIconRepository';
import {waitForServerIconApproval} from './waitForServerIconApproval';

export type ServerIconApplyResult =
  | {status: 'applied'}
  /** El archivo subió pero la validación sigue: el ícono aparece cuando se apruebe. */
  | {status: 'pending'}
  | {status: 'failed'; message: string};

/** Espera extra en segundo plano para una validación que tardó más de lo normal. */
const BACKGROUND_WAIT_MS = 120_000;

const REJECTED_MESSAGE =
  'La imagen fue rechazada: tiene que ser una imagen PNG, JPG o WEBP válida.';

/**
 * Sube un ícono nuevo y espera a que el servicio de imágenes lo apruebe. Si la validación se
 * demora, sigue esperando en segundo plano y llama a `onApproved` cuando termina; también lo
 * llama si se aprobó dentro de la espera normal.
 */
export async function uploadServerIcon(
  repository: ServerIconRepository,
  serverId: string,
  image: ServerIconImage,
  onApproved: (uploadId: string) => Promise<void> | void,
  onBackgroundFailure?: (message: string) => void,
): Promise<ServerIconApplyResult> {
  try {
    const uploadId = await repository.uploadIcon(serverId, image);
    const outcome = await waitForServerIconApproval(
      repository,
      serverId,
      uploadId,
    );
    if (outcome.status === 'rejected') {
      return {status: 'failed', message: REJECTED_MESSAGE};
    }
    if (outcome.status === 'pending') {
      void waitForServerIconApproval(repository, serverId, uploadId, {
        timeoutMs: BACKGROUND_WAIT_MS,
      })
        .then(late => {
          if (late.status === 'approved') return onApproved(uploadId);
          onBackgroundFailure?.(
            late.status === 'rejected'
              ? REJECTED_MESSAGE
              : 'La imagen sigue en validación. Se mostrará al quedar disponible.',
          );
        })
        .catch(() =>
          onBackgroundFailure?.('No se pudo confirmar el ícono del servidor.'),
        );
      return {status: 'pending'};
    }
    await onApproved(uploadId);
    return {status: 'applied'};
  } catch (error) {
    return {
      status: 'failed',
      message:
        error instanceof ServerIconError
          ? error.message
          : 'No se pudo guardar el ícono del servidor. Intentá de nuevo.',
    };
  }
}
