/**
 * Rol local de un servidor (`RoleResponse` de server-service). El color llega
 * normalizado en mayúsculas desde el backend (`RoleColor`), y `position` ordena
 * la presentación: todavía no expresa jerarquía de permisos. `permissions` son
 * los códigos vigentes del rol (`Permission`), en el orden del catálogo.
 */
export interface Role {
  roleId: number;
  name: string;
  /** Color hexadecimal `#RRGGBB`. */
  color: string;
  position: number;
  /** Códigos de permisos vigentes del rol, p. ej. `view_channels`. */
  permissions: string[];
}

/** Asignación de un rol a un miembro (`MemberRoleResponse`). */
export interface RoleAssignment {
  roleId: number;
  memberUsername: string;
}

/** Ordena por `position` y, a igual posición, por nombre. */
export function sortRoles(roles: Role[]): Role[] {
  return [...roles].sort((a, b) =>
    a.position === b.position
      ? a.name.localeCompare(b.name)
      : a.position - b.position,
  );
}

/** Color con el que arranca un rol nuevo hasta que se elige otro. */
export const DEFAULT_ROLE_COLOR = '#5B6EF5';
