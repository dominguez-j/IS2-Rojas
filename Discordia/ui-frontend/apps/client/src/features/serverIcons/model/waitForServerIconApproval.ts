import type {ServerIconRepository} from './ServerIconRepository';

export type ServerIconApprovalOutcome =
  | {status: 'approved'}
  | {status: 'rejected'; reason: string | null}
  | {status: 'pending'};

type WaitOptions = {
  intervalMs?: number;
  timeoutMs?: number;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
};

const defaultSleep = (ms: number) =>
  new Promise<void>(resolve => setTimeout(resolve, ms));

/**
 * Consulta el intento hasta que el servicio de imágenes lo aprueba o lo rechaza. La validación
 * suele tardar unos segundos; si se pasa del límite devuelve `pending` y el ícono aparece cuando
 * se apruebe. Un intento que terminó sin ser el vigente (vencido, cancelado o descartado porque
 * llegó uno más nuevo) cuenta como no aplicado.
 */
export async function waitForServerIconApproval(
  repository: ServerIconRepository,
  serverId: string,
  uploadId: string,
  {
    intervalMs = 1500,
    timeoutMs = 30_000,
    sleep = defaultSleep,
    now = Date.now,
  }: WaitOptions = {},
): Promise<ServerIconApprovalOutcome> {
  const deadline = now() + timeoutMs;
  for (;;) {
    const state = await repository.getUploadState(serverId, uploadId);
    if (state.status === 'APPROVED') return {status: 'approved'};
    if (state.status === 'REJECTED')
      return {status: 'rejected', reason: state.rejectionReason};
    if (state.status !== 'PENDING') return {status: 'rejected', reason: null};
    if (now() + intervalMs > deadline) return {status: 'pending'};
    await sleep(intervalMs);
  }
}
