import {useCallback, useEffect, useMemo, useState} from 'react';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  AdministratorSelfRevocationError,
  DefaultRoleDeletionError,
  MemberRoleAlreadyAssignedError,
  RoleAccessDeniedError,
  RoleHierarchyViolationError,
  RoleNameAlreadyExistsError,
} from '../model/RoleErrors';
import type {Role} from '../model/RoleModel';
import {sortRoles} from '../model/RoleModel';
import type {
  CreateRoleInput,
  RoleRepository,
  UpdateRoleInput,
} from '../model/RoleRepository';

/**
 * Mensajes por error de dominio. `useSubmitError` cae en un texto genérico
 * cuando el error no está en el mapa, así que alcanza con no mapear lo que no
 * queremos distinguir.
 */
function roleErrorMessage(error: unknown): string | null {
  if (error instanceof RoleAccessDeniedError) {
    return 'Solo el propietario del servidor puede administrar los roles.';
  }
  if (error instanceof RoleNameAlreadyExistsError) {
    return 'Ya existe un rol con ese nombre en el servidor.';
  }
  if (error instanceof MemberRoleAlreadyAssignedError) {
    return 'Ese miembro ya tiene el rol.';
  }
  if (error instanceof RoleHierarchyViolationError) {
    return 'No podés mover un rol que está por encima del tuyo en la jerarquía.';
  }
  if (error instanceof AdministratorSelfRevocationError) {
    return 'No podés quitarte a vos mismo el permiso de administrador.';
  }
  if (error instanceof DefaultRoleDeletionError) {
    return 'Este rol es el rol por defecto del servidor. Dejalo de configurar como rol por defecto antes de eliminarlo.';
  }
  return null;
}

/**
 * Estado de la pantalla de roles: la lista del servidor y las mutaciones.
 *
 * Cada mutación actualiza la lista en memoria en vez de volver a pedirla: el
 * backend devuelve el rol ya guardado, y `listMembers` se pide por rol desde el
 * modal de miembros.
 */
export function useRolesViewModel(
  repository: RoleRepository,
  serverId: string,
) {
  const {submitError, setSubmitError} = useSubmitError(roleErrorMessage);
  /** Limpia el error de mutación (p. ej. al descartar su toast). */
  const clearSubmitError = useCallback(
    () => setSubmitError(null),
    [setSubmitError],
  );
  const [roles, setRoles] = useState<Role[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;

    (async () => {
      try {
        const loaded = await repository.listRoles(serverId);
        if (cancelled) return;
        setRoles(sortRoles(loaded));
        setLoadFailed(false);
      } catch (error) {
        if (cancelled) return;
        setRoles([]);
        setLoadFailed(true);
        setSubmitError(error);
      }
      if (!cancelled) setIsLoading(false);
    })();
  }, [repository, serverId, setSubmitError]);

  const createRole = useCallback(
    async (input: CreateRoleInput): Promise<boolean> => {
      setSubmitError(null);
      try {
        const created = await repository.createRole(serverId, input);
        setRoles(current => sortRoles([...current, created]));
        return true;
      } catch (error) {
        setSubmitError(error);
        return false;
      }
    },
    [repository, serverId, setSubmitError],
  );

  const updateRole = useCallback(
    async (roleId: number, input: UpdateRoleInput): Promise<boolean> => {
      setSubmitError(null);
      try {
        const updated = await repository.updateRole(serverId, roleId, input);
        setRoles(current =>
          sortRoles(
            current.map(role => (role.roleId === roleId ? updated : role)),
          ),
        );
        return true;
      } catch (error) {
        setSubmitError(error);
        return false;
      }
    },
    [repository, serverId, setSubmitError],
  );

  const deleteRole = useCallback(
    async (roleId: number): Promise<boolean> => {
      setSubmitError(null);
      try {
        await repository.deleteRole(serverId, roleId);
        setRoles(current => current.filter(role => role.roleId !== roleId));
        return true;
      } catch (error) {
        setSubmitError(error);
        return false;
      }
    },
    [repository, serverId, setSubmitError],
  );

  const assignRole = useCallback(
    async (username: string, roleId: number): Promise<boolean> => {
      setSubmitError(null);
      try {
        await repository.assignRole(serverId, username, roleId);
        return true;
      } catch (error) {
        setSubmitError(error);
        return false;
      }
    },
    [repository, serverId, setSubmitError],
  );

  const removeRole = useCallback(
    async (username: string, roleId: number): Promise<boolean> => {
      setSubmitError(null);
      try {
        await repository.removeRole(serverId, username, roleId);
        return true;
      } catch (error) {
        setSubmitError(error);
        return false;
      }
    },
    [repository, serverId, setSubmitError],
  );

  return useMemo(
    () => ({
      roles,
      isLoading,
      loadFailed,
      submitError,
      clearSubmitError,
      createRole,
      updateRole,
      deleteRole,
      assignRole,
      removeRole,
    }),
    [
      assignRole,
      clearSubmitError,
      createRole,
      deleteRole,
      isLoading,
      loadFailed,
      removeRole,
      roles,
      submitError,
      updateRole,
    ],
  );
}
