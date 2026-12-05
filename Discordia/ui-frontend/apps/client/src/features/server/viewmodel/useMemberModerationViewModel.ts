import {useCallback, useMemo, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerMember} from '../model/ServerModel';
import {grantsPermission, highestRolePosition} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import type {Role} from '../../roles/model/RoleModel';

export type MemberModerationAction = 'kick' | 'ban';

export type PendingModeration = {
  action: MemberModerationAction;
  member: ServerMember;
};

type MemberModerationViewModelInput = {
  serverId: string;
  repository: ServerRepository;
  /** Se invoca cuando la acción terminó: la vista saca al miembro de la lista. */
  onModerated?: (member: ServerMember) => void;
  /** Roles del servidor con su posición y permisos. */
  roles: Role[];
  /**
   * Permisos efectivos del propio usuario sobre el servidor (`myPermissions` del detalle): los
   * calcula el backend con el mismo verificador que usa para el 403, así que no hay dos
   * verdades sobre qué puede moderar.
   */
  myPermissions?: string[];
  /**
   * Fila del propio usuario en la lista de miembros. Trae sus nombres de rol, que es lo que
   * define su posición en la jerarquía: el catálogo completo del servidor no dice qué tiene
   * asignados y usarlo haría que cualquiera escalara por encima de roles ajenos.
   */
  currentMember?: ServerMember | null;
  /** Username de la sesión actual. */
  currentUsername?: string | null;
  /** Quién está a cargo del servidor: está por encima de todo rol y siempre puede moderar. */
  isOwner?: boolean;
};

const KICK_PERMISSION = 'kick_members';
const BAN_PERMISSION = 'ban_members';

/**
 * Flujo de expulsar/banear desde la lista de miembros: mantiene la acción
 * pendiente mientras el modal de confirmación está abierto, el estado de la
 * petición y el mensaje de error. Los 403/404/409 que server-service documenta
 * para kick y ban llegan como `MemberModerationError` con mensaje propio; los
 * demás estados caen en el mensaje genérico.
 */
export function useMemberModerationViewModel({
  serverId,
  repository,
  onModerated,
  roles,
  myPermissions,
  currentMember,
  currentUsername,
  isOwner,
}: MemberModerationViewModelInput) {
  const [pending, setPending] = useState<PendingModeration | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const open = useCallback(
    (action: MemberModerationAction, member: ServerMember) => {
      setError(null);
      setPending({action, member});
    },
    [],
  );

  const close = useCallback(() => {
    if (isSubmitting) {
      return;
    }
    setError(null);
    setPending(null);
  }, [isSubmitting]);
  const clearError = useCallback(() => setError(null), []);

  /**
   * Posición más alta entre los roles que el usuario tiene asignados. Solo cuenta los suyos:
   * con el catálogo entero, cualquiera heredaría el rol más alto del servidor. Sin roles propios
   * (solo `@everyone`) queda en 0, que es la base de la jerarquía.
   */
  const currentHighestPosition = useMemo(
    () => highestRolePosition(currentMember, roles),
    [currentMember, roles],
  );

  const hasPermission = useCallback(
    (action: MemberModerationAction): boolean => {
      const required = action === 'kick' ? KICK_PERMISSION : BAN_PERMISSION;
      return grantsPermission(myPermissions, required);
    },
    [myPermissions],
  );

  /**
   * CA2 (jerarquía) y CA3 (permisos): no se puede expulsar/banear a quien tiene un rol igual o
   * superior, ni sin el permiso correspondiente. El propietario del servidor siempre puede: está
   * por encima de cualquier rol, así que su caso no se resuelve por posición.
   */
  const canModerate = useCallback(
    (member: ServerMember, action: MemberModerationAction): boolean => {
      if (member.username === currentUsername) {
        return false;
      }
      if (!hasPermission(action)) {
        return false;
      }
      if (isOwner) {
        return true;
      }
      return highestRolePosition(member, roles) < currentHighestPosition;
    },
    [currentUsername, hasPermission, isOwner, roles, currentHighestPosition],
  );

  const confirm = useCallback(
    async (reason?: string) => {
      if (!pending || isSubmitting) {
        return;
      }

      // Defensa: si la UI no ocultó la acción, el ViewModel tampoco la ejecuta.
      if (!canModerate(pending.member, pending.action)) {
        setError('No podés realizar esta acción sobre ese miembro.');
        return;
      }

      const username = pending.member.username;
      if (!username) {
        // GET /members siempre trae el username: sin él no hay con qué llamar al
        // backend, así que se informa el problema en el modal en vez de fallar.
        setError('No se pudo identificar al miembro.');
        return;
      }

      (async () => {
        try {
          setIsSubmitting(true);
          setError(null);
          if (pending.action === 'kick') {
            if (reason) {
              await repository.kickMember(serverId, username, reason);
            } else {
              await repository.kickMember(serverId, username);
            }
          } else {
            if (reason) {
              await repository.banMember(serverId, username, reason);
            } else {
              await repository.banMember(serverId, username);
            }
          }
          onModerated?.(pending.member);
          setPending(null);
        } catch (caught) {
          setError(
            caught instanceof MemberModerationError
              ? caught.message
              : 'No se pudo completar la acción. Intentá de nuevo.',
          );
        } finally {
          setIsSubmitting(false);
        }
      })();
    },
    [canModerate, isSubmitting, onModerated, pending, repository, serverId],
  );

  return {
    pending,
    isSubmitting,
    error,
    open,
    close,
    clearError,
    confirm,
    canModerate,
    hasPermission,
  };
}
