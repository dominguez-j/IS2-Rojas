import {ApiClient, ApiError} from '@discordia/api-client';
import {
  ADMINISTRATOR_SELF_REVOCATION_TYPE,
  DEFAULT_ROLE_DELETION_TYPE,
  ROLE_HIERARCHY_VIOLATION_TYPE,
} from '@discordia/contracts';

import {HttpRoleRepository} from '../data/HttpRoleRepository';
import {
  AdministratorSelfRevocationError,
  DefaultRoleDeletionError,
  MemberRoleAlreadyAssignedError,
  RoleAccessDeniedError,
  RoleHierarchyViolationError,
  RoleNameAlreadyExistsError,
} from '../model/RoleErrors';

const SERVER_ID = '01a0cf38-c96c-7cc1-86a4-ac40b76eab9d';

function roleResponse(overrides: Partial<Record<string, unknown>> = {}) {
  return {
    roleId: 7,
    serverId: SERVER_ID,
    name: 'Moderador',
    color: '#5B6EF5',
    position: 0,
    createdAt: '2026-10-05T12:00:00Z',
    permissions: [],
    ...overrides,
  };
}

function response(status: number, body: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  };
}

function setup(status: number, body: unknown) {
  const fetchFn = jest.fn().mockResolvedValue(response(status, body));
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  return {repository: new HttpRoleRepository(client), fetchFn};
}

const authHeaders = {Authorization: 'Bearer test-access-token'};
const jsonHeaders = {
  Authorization: 'Bearer test-access-token',
  'Content-Type': 'application/json',
};

describe('HttpRoleRepository', () => {
  it('listRoles pide los roles del servidor y mapea al modelo', async () => {
    const {repository, fetchFn} = setup(200, [
      roleResponse({roleId: 8, name: 'Admin', position: 1}),
      roleResponse(),
    ]);

    const roles = await repository.listRoles(SERVER_ID);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles`,
      {method: 'GET', headers: authHeaders, body: undefined},
    );
    expect(roles).toEqual([
      {
        roleId: 8,
        name: 'Admin',
        color: '#5B6EF5',
        position: 1,
        permissions: [],
      },
      {
        roleId: 7,
        name: 'Moderador',
        color: '#5B6EF5',
        position: 0,
        permissions: [],
      },
    ]);
  });

  it('createRole hace POST y devuelve el rol creado', async () => {
    const {repository, fetchFn} = setup(
      201,
      roleResponse({permissions: ['view_channels']}),
    );

    const created = await repository.createRole(SERVER_ID, {
      name: 'Moderador',
      color: '#5B6EF5',
      permissions: ['view_channels'],
    });

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles`,
      {
        method: 'POST',
        headers: jsonHeaders,
        body: JSON.stringify({
          name: 'Moderador',
          color: '#5B6EF5',
          permissions: ['view_channels'],
        }),
      },
    );
    expect(created).toEqual({
      roleId: 7,
      name: 'Moderador',
      color: '#5B6EF5',
      position: 0,
      permissions: ['view_channels'],
    });
  });

  it('createRole omite los permisos cuando no vienen en el input', async () => {
    const {repository, fetchFn} = setup(201, roleResponse());

    await repository.createRole(SERVER_ID, {
      name: 'Moderador',
      color: '#5B6EF5',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles`,
      {
        method: 'POST',
        headers: jsonHeaders,
        body: JSON.stringify({name: 'Moderador', color: '#5B6EF5'}),
      },
    );
  });

  it('createRole traduce el 409 a nombre repetido', async () => {
    const {repository} = setup(409, {title: 'Conflict'});

    await expect(
      repository.createRole(SERVER_ID, {name: 'Moderador', color: '#5B6EF5'}),
    ).rejects.toBeInstanceOf(RoleNameAlreadyExistsError);
  });

  it('updateRole manda solo los campos definidos', async () => {
    const {repository, fetchFn} = setup(
      200,
      roleResponse({name: 'Moderación'}),
    );

    await repository.updateRole(SERVER_ID, 7, {name: 'Moderación'});

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles/7`,
      {
        method: 'PATCH',
        headers: jsonHeaders,
        body: JSON.stringify({name: 'Moderación'}),
      },
    );
  });

  it('updateRole manda la posición cuando cambia', async () => {
    const {repository, fetchFn} = setup(200, roleResponse({position: 3}));

    const updated = await repository.updateRole(SERVER_ID, 7, {position: 3});

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles/7`,
      {
        method: 'PATCH',
        headers: jsonHeaders,
        body: JSON.stringify({position: 3}),
      },
    );
    expect(updated.position).toBe(3);
  });

  it('updateRole manda el conjunto de permisos cuando cambia', async () => {
    const {repository, fetchFn} = setup(
      200,
      roleResponse({permissions: ['ban_members']}),
    );

    const updated = await repository.updateRole(SERVER_ID, 7, {
      permissions: ['ban_members'],
    });

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles/7`,
      {
        method: 'PATCH',
        headers: jsonHeaders,
        body: JSON.stringify({permissions: ['ban_members']}),
      },
    );
    expect(updated.permissions).toEqual(['ban_members']);
  });

  it('updateRole propaga otros errores como ApiError', async () => {
    const {repository} = setup(404, {title: 'Not found'});

    const error = await repository
      .updateRole(SERVER_ID, 7, {name: 'x'})
      .catch((thrown: unknown) => thrown);

    expect(error).toBeInstanceOf(ApiError);
    expect(error).not.toBeInstanceOf(RoleAccessDeniedError);
  });

  it('deleteRole borra el rol y resuelve sin cuerpo', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.deleteRole(SERVER_ID, 7)).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/roles/7`,
      {method: 'DELETE', headers: authHeaders, body: undefined},
    );
  });

  it('deleteRole traduce el 403 a falta de permisos', async () => {
    const {repository} = setup(403, {title: 'Forbidden'});

    await expect(repository.deleteRole(SERVER_ID, 7)).rejects.toBeInstanceOf(
      RoleAccessDeniedError,
    );
  });

  it('listMembers pide todos los miembros del servidor', async () => {
    const {repository, fetchFn} = setup(200, [
      {username: 'nico', joinedAt: '2026-09-23T17:03:20Z'},
      {username: 'ana', joinedAt: '2026-09-24T10:00:00Z'},
    ]);

    const members = await repository.listMembers(SERVER_ID);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/members`,
      {method: 'GET', headers: authHeaders, body: undefined},
    );
    expect(members).toEqual(['nico', 'ana']);
  });

  it('listMembers filtra por rol con el query roleId', async () => {
    const {repository, fetchFn} = setup(200, [
      {username: 'nico', joinedAt: '2026-09-23T17:03:20Z'},
    ]);

    await expect(repository.listMembers(SERVER_ID, 7)).resolves.toEqual([
      'nico',
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/members?roleId=7`,
      {method: 'GET', headers: authHeaders, body: undefined},
    );
  });

  it('assignRole hace POST sobre el miembro y devuelve la asignación', async () => {
    const {repository, fetchFn} = setup(201, {
      serverId: SERVER_ID,
      memberUsername: 'nico',
      roleId: 7,
      assignedAt: '2026-10-05T12:00:00Z',
    });

    const assignment = await repository.assignRole(SERVER_ID, 'nico', 7);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/members/nico/roles/7`,
      {method: 'POST', headers: authHeaders, body: undefined},
    );
    expect(assignment).toEqual({roleId: 7, memberUsername: 'nico'});
  });

  it('assignRole traduce el 409 a "ya tiene ese rol"', async () => {
    const {repository} = setup(409, {title: 'Conflict'});

    await expect(
      repository.assignRole(SERVER_ID, 'nico', 7),
    ).rejects.toBeInstanceOf(MemberRoleAlreadyAssignedError);
  });

  it('removeRole hace DELETE sobre el miembro', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(
      repository.removeRole(SERVER_ID, 'nico', 7),
    ).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/members/nico/roles/7`,
      {method: 'DELETE', headers: authHeaders, body: undefined},
    );
  });

  it('codifica el username en la ruta de asignación', async () => {
    const {repository, fetchFn} = setup(204, null);

    await repository.removeRole(SERVER_ID, 'n.ico', 7);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example/api/v1/servers/${SERVER_ID}/members/n.ico/roles/7`,
      {method: 'DELETE', headers: authHeaders, body: undefined},
    );
  });

  it('traduce el 403 a falta de permisos también al asignar', async () => {
    const {repository} = setup(403, {title: 'Forbidden'});

    await expect(
      repository.assignRole(SERVER_ID, 'nico', 7),
    ).rejects.toBeInstanceOf(RoleAccessDeniedError);
  });

  it('traduce el 403 de jerarquía al mover un rol, no al de permisos', async () => {
    // Comparte 403 con la falta de permiso: los separa el `type` del ProblemDetail.
    const {repository} = setup(403, {
      type: ROLE_HIERARCHY_VIOLATION_TYPE,
      detail: 'Cannot reorder a role that is above your own in the hierarchy',
    });

    await expect(
      repository.updateRole(SERVER_ID, 7, {position: 0}),
    ).rejects.toBeInstanceOf(RoleHierarchyViolationError);
  });

  it('traduce el 409 de quitarse administrator a sí mismo, no al nombre repetido', async () => {
    const {repository} = setup(409, {
      type: ADMINISTRATOR_SELF_REVOCATION_TYPE,
      detail: "Cannot remove the 'administrator' permission from your own role",
    });

    await expect(
      repository.updateRole(SERVER_ID, 7, {permissions: ['view_channels']}),
    ).rejects.toBeInstanceOf(AdministratorSelfRevocationError);
  });

  it('un 409 sin type sigue siendo el conflicto de nombre repetido', async () => {
    const {repository} = setup(409, {title: 'Conflict'});

    await expect(
      repository.updateRole(SERVER_ID, 7, {name: 'Admin'}),
    ).rejects.toBeInstanceOf(RoleNameAlreadyExistsError);
  });

  it('traduce el 409 de borrar el rol por defecto, no al conflicto de nombre', async () => {
    const {repository} = setup(409, {
      type: DEFAULT_ROLE_DELETION_TYPE,
      detail: "Cannot delete the role configured as the server's default role",
    });

    await expect(repository.deleteRole(SERVER_ID, 7)).rejects.toBeInstanceOf(
      DefaultRoleDeletionError,
    );
  });
});
