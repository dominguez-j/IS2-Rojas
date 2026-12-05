/**
 * Error de dominio cuando el gateway responde 403 a una operación de roles.
 *
 * Server-service solo deja administrar roles al propietario del servidor: la
 * capa de datos traduce el 403 para que el ViewModel no dependa del transporte.
 */
export class RoleAccessDeniedError extends Error {
  constructor(
    message = 'Solo el propietario del servidor puede administrar los roles',
  ) {
    super(message);
    this.name = 'RoleAccessDeniedError';
  }
}

/**
 * Error de dominio cuando el nombre del rol ya existe en ese servidor (409).
 * Solo se traduce en las operaciones sobre el rol: el backend usa el mismo 409
 * para "el rol ya está asignado", que es otro error.
 */
export class RoleNameAlreadyExistsError extends Error {
  constructor(message = 'Ya existe un rol con ese nombre en el servidor') {
    super(message);
    this.name = 'RoleNameAlreadyExistsError';
  }
}

/**
 * Error de dominio cuando se intenta mover un rol por encima del propio en la jerarquía.
 * Comparte el 403 con la falta de permiso: server-service lo distingue por el `type` del
 * `ProblemDetail`, así que acá llega yatraducido.
 */
export class RoleHierarchyViolationError extends Error {
  constructor(
    message = 'No podés mover un rol que está por encima del tuyo en la jerarquía',
  ) {
    super(message);
    this.name = 'RoleHierarchyViolationError';
  }
}

/**
 * Error de dominio cuando un administrador intenta quitarse `administrator` de su propio rol
 * (409): dejaría al servidor sin nadie que pueda administrarlo.
 */
export class AdministratorSelfRevocationError extends Error {
  constructor(
    message = 'No podés quitarte a vos mismo el permiso de administrador',
  ) {
    super(message);
    this.name = 'AdministratorSelfRevocationError';
  }
}

/**
 * Error de dominio cuando se intenta borrar el rol que el servidor tiene configurado como rol por
 * defecto (409). No es un rol protegido para siempre: la vía es dejar de configurarlo y borrarlo
 * después.
 */
export class DefaultRoleDeletionError extends Error {
  constructor(
    message = 'Este rol es el rol por defecto del servidor. Dejalo de configurar como rol por defecto antes de eliminarlo.',
  ) {
    super(message);
    this.name = 'DefaultRoleDeletionError';
  }
}

/** Error de dominio cuando el miembro ya tiene ese rol asignado (409). */
export class MemberRoleAlreadyAssignedError extends Error {
  constructor(message = 'El miembro ya tiene ese rol asignado') {
    super(message);
    this.name = 'MemberRoleAlreadyAssignedError';
  }
}
