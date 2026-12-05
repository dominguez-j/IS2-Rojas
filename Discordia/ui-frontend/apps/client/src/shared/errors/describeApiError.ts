import {ApiError} from '@discordia/api-client';
import {describeHttpStatus} from '@discordia/contracts';

/**
 * Mensaje para mostrar de un error que viene de cualquier capa, con este orden:
 *
 * 1. Un error de dominio ya trae su texto en español (`RoleNameAlreadyExistsError`,
 *    `InvitationBannedError`, …), así que se respeta tal cual.
 * 2. Si es un `ApiError`, se traduce por estado con la tabla común. El `message`
 *    de `ApiError` es `Request failed with status N` y su `body` trae el `detail`
 *    del backend, que es inglés técnico y nunca se muestra al usuario.
 * 3. `fallback` para lo que no sea HTTP: un fallo de red, por ejemplo.
 *
 * La tabla excepción → estado → mensaje está en `docs/errores-del-gateway.md`.
 */
export function describeApiError(error: unknown, fallback: string): string {
  if (error instanceof ApiError) {
    return describeHttpStatus(error.status);
  }
  if (error instanceof Error && error.message) {
    return error.message;
  }
  return fallback;
}
