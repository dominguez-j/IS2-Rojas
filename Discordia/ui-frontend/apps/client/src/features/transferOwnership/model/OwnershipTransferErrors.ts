/**
 * Errores de dominio de la transferencia de propiedad. La capa de datos traduce
 * los status de server-service según la operación, porque el mismo código
 * significa cosas distintas al iniciar y al responder (p. ej. el 409).
 */

/** 422 al iniciar o al aceptar: el destinatario no es (o dejó de ser) miembro. */
export class TransferTargetNotMemberError extends Error {
  constructor(message = 'Esa persona no es miembro del servidor.') {
    super(message);
    this.name = 'TransferTargetNotMemberError';
  }
}

/** 409 al iniciar: el servidor ya tiene una transferencia esperando respuesta. */
export class TransferAlreadyPendingError extends Error {
  constructor(
    message = 'Ya hay una transferencia pendiente para este servidor.',
  ) {
    super(message);
    this.name = 'TransferAlreadyPendingError';
  }
}

/** 409 al responder: la transferencia ya fue aceptada o rechazada. */
export class TransferAlreadyRespondedError extends Error {
  constructor(message = 'Esta transferencia ya fue respondida.') {
    super(message);
    this.name = 'TransferAlreadyRespondedError';
  }
}

/** 403: iniciar sin ser el propietario o responder sin ser el destinatario. */
export class TransferNotAllowedError extends Error {
  constructor(message = 'No tenés permiso para hacer esta transferencia.') {
    super(message);
    this.name = 'TransferNotAllowedError';
  }
}

/** Mensaje para la UI: el de un error de dominio conocido, o `fallback`. */
export function transferErrorMessage(error: unknown, fallback: string): string {
  const known =
    error instanceof TransferTargetNotMemberError ||
    error instanceof TransferAlreadyPendingError ||
    error instanceof TransferAlreadyRespondedError ||
    error instanceof TransferNotAllowedError;
  return known ? error.message : fallback;
}
