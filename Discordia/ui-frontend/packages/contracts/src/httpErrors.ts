/**
 * Traducción por defecto de los estados HTTP que devuelve el gateway.
 *
 * El backend responde `ProblemDetail` (RFC 9457) con `detail` en inglés y técnico
 * (`"User ana is banned from server <uuid>"`), así que **no se muestra al usuario**:
 * el gateway solo se apoya en `status`. Esta tabla es el piso común para todos los
 * casos; los casos con significado propio (baneo, rol @everyone protegido, invitación
 * vencida) se resuelven con un error de dominio en la feature, que tiene prioridad
 * sobre lo de acá.
 *
 * El detalle completo de excepción → estado → mensaje está en
 * `docs/errores-del-gateway.md`. Cada excepción nueva del backend obliga a revisar
 * esa tabla: acá solo viven los estados genéricos.
 */
const BY_STATUS: Record<number, string> = {
  400: 'La solicitud no es válida.',
  401: 'Tu sesión expiró. Volvé a iniciar sesión.',
  403: 'No tenés permisos para realizar esta acción.',
  404: 'No encontramos lo que estabas buscando.',
  409: 'Eso ya existe o entra en conflicto con el estado actual.',
  415: 'El contenido enviado no tiene un formato válido.',
  422: 'Los datos enviados no son válidos. Revisá los campos e intentá de nuevo.',
  423: 'El PIN quedó bloqueado por intentos fallidos. Probá de nuevo más tarde.',
  500: 'Ocurrió un error en el servidor. Intentá de nuevo más tarde.',
  502: 'No pudimos conectarnos con el servicio. Probá de nuevo en un momento.',
  503: 'El servicio no está disponible en este momento.',
};

const UNKNOWN_STATUS =
  'Ocorrió un error inesperado. Intentá de nuevo más tarde.';

/** Mensaje en español para un estado del gateway, con texto genérico si no está en la tabla. */
export function describeHttpStatus(status: number): string {
  return BY_STATUS[status] ?? UNKNOWN_STATUS;
}

/**
 * `type` del `ProblemDetail` con el que server-service responde cuando se intenta moderar a un
 * miembro con un rol igual o superior. Viene en 403, igual que la falta de permiso, así que el
 * status solo no alcanza para distinguirlos: hay que mirar el `type`.
 */
export const MEMBER_HIERARCHY_VIOLATION_TYPE =
  'urn:discordia:problem:member-hierarchy-violation';

/** `type` del rechazo al mover un rol por encima del propio. También 403. */
export const ROLE_HIERARCHY_VIOLATION_TYPE =
  'urn:discordia:problem:role-hierarchy-violation';

/** `type` del rechazo a quitarse `administrator` del propio rol. Es 409. */
export const ADMINISTRATOR_SELF_REVOCATION_TYPE =
  'urn:discordia:problem:administrator-self-revocation';

/** `type` del rechazo a borrar el rol configurado como rol por defecto. Es 409. */
export const DEFAULT_ROLE_DELETION_TYPE =
  'urn:discordia:problem:default-role-deletion';

/** `type` del rechazo a reportar algo que ya tiene un reporte pendiente propio. Es 409. */
export const REPORT_ALREADY_PENDING_TYPE =
  'urn:discordia:problem:report-already-pending';

/**
 * Compara el `type` de un `ProblemDetail` contra el marcador buscado. Varios rechazos comparten
 * estado entre sí (los dos de jerarquía son 403), así que el status no alcanza y hay que mirar el
 * `type`.
 */
export function isProblemType(body: unknown, type: string): boolean {
  return (
    typeof body === 'object' &&
    body !== null &&
    (body as {type?: unknown}).type === type
  );
}

/** ¿El `ProblemDetail` corresponde a un intento de moderar por encima de la jerarquía? */
export function isMemberHierarchyViolation(body: unknown): boolean {
  return isProblemType(body, MEMBER_HIERARCHY_VIOLATION_TYPE);
}

/** ¿El `ProblemDetail` corresponde a mover un rol por encima del propio? */
export function isRoleHierarchyViolation(body: unknown): boolean {
  return isProblemType(body, ROLE_HIERARCHY_VIOLATION_TYPE);
}

/** ¿El `ProblemDetail` corresponde a quitarse `administrator` del propio rol? */
export function isAdministratorSelfRevocation(body: unknown): boolean {
  return isProblemType(body, ADMINISTRATOR_SELF_REVOCATION_TYPE);
}

/** ¿El `ProblemDetail` corresponde a borrar el rol por defecto del servidor? */
export function isDefaultRoleDeletion(body: unknown): boolean {
  return isProblemType(body, DEFAULT_ROLE_DELETION_TYPE);
}

/** ¿El `ProblemDetail` corresponde a un reporte pendiente duplicado? */
export function isReportAlreadyPending(body: unknown): boolean {
  return isProblemType(body, REPORT_ALREADY_PENDING_TYPE);
}
