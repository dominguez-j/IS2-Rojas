import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  CreateRoleRequest,
  MemberRoleResponse,
  RoleResponse,
  ServerMemberResponse,
  UpdateRoleRequest,
} from '@discordia/contracts';

import {
  isAdministratorSelfRevocation,
  isDefaultRoleDeletion,
  isRoleHierarchyViolation,
} from '@discordia/contracts';

import {
  AdministratorSelfRevocationError,
  DefaultRoleDeletionError,
  MemberRoleAlreadyAssignedError,
  RoleAccessDeniedError,
  RoleHierarchyViolationError,
  RoleNameAlreadyExistsError,
} from '../model/RoleErrors';
import type {Role, RoleAssignment} from '../model/RoleModel';
import type {
  CreateRoleInput,
  RoleRepository,
  UpdateRoleInput,
} from '../model/RoleRepository';

/**
 * Traduce los errores de una operación de rol a errores de dominio. Los rechazos por jerarquía y
 * por auto-privilegio se distinguen del resto por el `type` del `ProblemDetail`: comparten status
 * con otros rechazos (403 y 409 respectivamente) y sin ese `type` se mostraría el mensaje
 * equivocado.
 */
function mapRoleError(error: unknown, conflict?: Error): unknown {
  if (error instanceof ApiError) {
    if (isRoleHierarchyViolation(error.body)) {
      return new RoleHierarchyViolationError();
    }
    if (isAdministratorSelfRevocation(error.body)) {
      return new AdministratorSelfRevocationError();
    }
    if (isDefaultRoleDeletion(error.body)) {
      return new DefaultRoleDeletionError();
    }
    if (error.status === 403) {
      return new RoleAccessDeniedError();
    }
    if (error.status === 409 && conflict) {
      return conflict;
    }
  }
  return error;
}

function toRole(response: RoleResponse): Role {
  return {
    roleId: response.roleId,
    name: response.name,
    color: response.color,
    position: response.position,
    permissions: response.permissions,
  };
}

function toAssignment(response: MemberRoleResponse): RoleAssignment {
  return {roleId: response.roleId, memberUsername: response.memberUsername};
}

/** Roles locales del servidor contra server-service. */
export class HttpRoleRepository implements RoleRepository {
  constructor(private readonly client: ApiClient) {}

  async listRoles(serverId: string): Promise<Role[]> {
    try {
      const roles = await this.client.request<RoleResponse[]>(
        Endpoints.servers.roles(serverId),
        {auth: true},
      );
      return roles.map(toRole);
    } catch (error) {
      throw mapRoleError(error);
    }
  }

  async createRole(serverId: string, input: CreateRoleInput): Promise<Role> {
    const body: CreateRoleRequest = {
      name: input.name,
      color: input.color,
      ...(input.permissions !== undefined
        ? {permissions: input.permissions}
        : {}),
    };
    try {
      const role = await this.client.request<RoleResponse>(
        Endpoints.servers.roles(serverId),
        {method: 'POST', body, auth: true},
      );
      return toRole(role);
    } catch (error) {
      throw mapRoleError(error, new RoleNameAlreadyExistsError());
    }
  }

  async updateRole(
    serverId: string,
    roleId: number,
    input: UpdateRoleInput,
  ): Promise<Role> {
    // El backend aplica solo los campos presentes: mandar `undefined` haría que
    // el body fuera `{name: undefined}` y el PATCH no cambiaría nada.
    const body: UpdateRoleRequest = {
      ...(input.name !== undefined ? {name: input.name} : {}),
      ...(input.color !== undefined ? {color: input.color} : {}),
      ...(input.position !== undefined ? {position: input.position} : {}),
      ...(input.permissions !== undefined
        ? {permissions: input.permissions}
        : {}),
    };
    try {
      const role = await this.client.request<RoleResponse>(
        Endpoints.servers.role(serverId, roleId),
        {method: 'PATCH', body, auth: true},
      );
      return toRole(role);
    } catch (error) {
      throw mapRoleError(error, new RoleNameAlreadyExistsError());
    }
  }

  async deleteRole(serverId: string, roleId: number): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.role(serverId, roleId),
        {
          method: 'DELETE',
          auth: true,
        },
      );
    } catch (error) {
      throw mapRoleError(error);
    }
  }

  /** Miembros del servidor; con `roleId` devuelve solo los que tienen ese rol. */
  async listMembers(serverId: string, roleId?: number): Promise<string[]> {
    const path =
      roleId === undefined
        ? Endpoints.servers.members(serverId)
        : Endpoints.servers.membersByRole(serverId, roleId);
    const members = await this.client.request<ServerMemberResponse[]>(path, {
      auth: true,
    });
    return members.map(member => member.username);
  }

  async assignRole(
    serverId: string,
    username: string,
    roleId: number,
  ): Promise<RoleAssignment> {
    try {
      const assignment = await this.client.request<MemberRoleResponse>(
        Endpoints.servers.memberRole(serverId, username, roleId),
        {method: 'POST', auth: true},
      );
      return toAssignment(assignment);
    } catch (error) {
      throw mapRoleError(error, new MemberRoleAlreadyAssignedError());
    }
  }

  async removeRole(
    serverId: string,
    username: string,
    roleId: number,
  ): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.memberRole(serverId, username, roleId),
        {method: 'DELETE', auth: true},
      );
    } catch (error) {
      throw mapRoleError(error, new MemberRoleAlreadyAssignedError());
    }
  }
}
