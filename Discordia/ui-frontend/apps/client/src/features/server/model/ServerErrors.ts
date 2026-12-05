/**
 * Error de dominio de las acciones de moderación sobre miembros (expulsar,
 * banear, levantar ban). El repository traduce a este error los estados que el
 * backend documenta para esas operaciones (403 sin permiso, 404 sobre un
 * miembro o ban inexistente, 409 sobre el propietario o un ban duplicado); los
 * demás estados se propagan como `ApiError` y la vista los resuelve con un
 * mensaje genérico.
 */
export class MemberModerationError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'MemberModerationError';
  }
}

/**
 * Error de dominio cuando el usuario autenticado no es el dueño del servidor.
 * El backend responde 403 en ese caso y la capa de datos lo traduce a este tipo
 * para que el ViewModel no dependa de detalles de transporte (HTTP).
 */
export class ServerAccessDeniedError extends Error {
  constructor(message = 'Solo el dueño puede realizar esta acción') {
    super(message);
    this.name = 'ServerAccessDeniedError';
  }
}

/**
 * El servidor ya no existe o el usuario dejó de tener acceso a él. La capa de
 * datos traduce el 404 para que el ViewModel saque el servidor de la barra y
 * vuelva al inicio en vez de mostrar un error genérico.
 */
export class ServerNotFoundError extends Error {
  constructor(message = 'Este servidor ya no existe o fue eliminado.') {
    super(message);
    this.name = 'ServerNotFoundError';
  }
}

/**
 * El servidor rechazó borrar un mensaje por falta de permisos (código
 * `forbidden` del protocolo WebSocket). La capa de datos lo traduce a este tipo
 * para que el ViewModel muestre un aviso específico.
 */
export class MessageDeleteForbiddenError extends Error {
  constructor(message = 'No tenés permisos para eliminar este mensaje.') {
    super(message);
    this.name = 'MessageDeleteForbiddenError';
  }
}

/**
 * El servidor rechazó editar un mensaje que no es del usuario: solo el autor
 * puede editarlo, aunque tenga `manage_messages`.
 */
export class MessageEditForbiddenError extends Error {
  constructor(message = 'Solo podés editar tus propios mensajes.') {
    super(message);
    this.name = 'MessageEditForbiddenError';
  }
}

/**
 * El servidor rechazó enviar un mensaje porque contiene una palabra prohibida
 * (código `blocked_word` del protocolo WebSocket). El motivo no revela cuál fue
 * la palabra para que no se puedan probar las de la lista.
 */
/** El contacto está bloqueado en alguna dirección; no se puede iniciar el DM. */
export class DirectMessageBlockedError extends Error {
  constructor(
    message = 'No podés enviar mensajes a este usuario porque hay un bloqueo.',
  ) {
    super(message);
    this.name = 'DirectMessageBlockedError';
  }
}

export class MessageBlockedError extends Error {
  constructor(message = 'Tu mensaje contiene una palabra no permitida.') {
    super(message);
    this.name = 'MessageBlockedError';
  }
}

/**
 * El servidor rechazó un reporte porque el usuario ya tiene uno pendiente sobre
 * el mismo contenido (CA2 del reporte). El backend responde 409 con `type` propio.
 */
export class ReportAlreadyPendingError extends Error {
  constructor(
    message = 'Ya reportaste este contenido y tu reporte sigue pendiente.',
  ) {
    super(message);
    this.name = 'ReportAlreadyPendingError';
  }
}

/**
 * Por qué no se pudo abandonar un servidor: `owner` cuando quien sale es el
 * propietario (409; antes tiene que transferirlo o eliminarlo) y `notMember`
 * cuando ya no era miembro (404, por ejemplo si lo expulsaron mientras tanto).
 */
export type LeaveServerFailure = 'owner' | 'notMember';

export class LeaveServerError extends Error {
  constructor(readonly reason: LeaveServerFailure) {
    super(
      reason === 'owner'
        ? 'Sos el propietario: transferí la propiedad o eliminá el servidor antes de salir.'
        : 'Ya no sos miembro de este servidor.',
    );
    this.name = 'LeaveServerError';
  }
}

/** El historial dejó de estar disponible; la copia local no debe seguir visible. */
export class MessageHistoryUnavailableError extends Error {
  constructor() {
    super('No tenés acceso a los mensajes de este canal.');
    this.name = 'MessageHistoryUnavailableError';
  }
}
