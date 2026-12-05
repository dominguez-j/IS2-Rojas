import type {Role, RoleAssignment} from './RoleModel';

/** Datos para crear un rol (`CreateRoleRequest`). */
export type CreateRoleInput = {
  name: string;
  color: string;
  /** Códigos de permisos; si se omite el rol empieza sin permisos. */
  permissions?: string[];
};

/**
 * Datos para editar un rol (`UpdateRoleRequest`). Todos los campos son
 * opcionales: el backend aplica solo los que llegan. `permissions` reemplaza al
 * conjunto completo (un arreglo vacío le quita todos los permisos).
 */
export type UpdateRoleInput = {
  name?: string;
  color?: string;
  position?: number;
  permissions?: string[];
};

/**
 * Contrato de la gestión de roles locales de un servidor.
 *
 * `listMembers` devuelve usernames, no perfiles: server-service solo expone
 * `username` y `joinedAt` en sus miembros, así que resolver alias y avatares
 * sería un pedido por miembro a user-service que esta pantalla no necesita.
 */
export interface RoleRepository {
  listRoles(serverId: string): Promise<Role[]>;
  createRole(serverId: string, input: CreateRoleInput): Promise<Role>;
  updateRole(
    serverId: string,
    roleId: number,
    input: UpdateRoleInput,
  ): Promise<Role>;
  deleteRole(serverId: string, roleId: number): Promise<void>;
  listMembers(serverId: string, roleId?: number): Promise<string[]>;
  assignRole(
    serverId: string,
    username: string,
    roleId: number,
  ): Promise<RoleAssignment>;
  removeRole(serverId: string, username: string, roleId: number): Promise<void>;
}
