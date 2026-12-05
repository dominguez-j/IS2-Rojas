import {useCallback, useEffect, useRef, useState} from 'react';

import type {ActiveServerInvitation} from '../model/ServerInvitation';
import type {ServerInvitationRepository} from '../model/ServerInvitationRepository';

type ActiveInvitationsViewModelInput = {
  serverId: string;
  repository: ServerInvitationRepository;
};

/**
 * Listado de invitaciones activas con su revocación. Vive separado del flujo
 * de creación porque solo la pantalla de ajustes lo muestra: el modal de
 * invitar ya no lista ni revoca.
 *
 * No carga solo: la pantalla lo llama con `reload` al ganar foco
 * (`useIsFocused`), que cubre el primer montaje y el regreso del modal de
 * invitar.
 */
export function useActiveInvitationsViewModel({
  serverId,
  repository,
}: ActiveInvitationsViewModelInput) {
  const [activeInvitations, setActiveInvitations] = useState<
    ActiveServerInvitation[]
  >([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [revokingInvitationId, setRevokingInvitationId] = useState<
    string | null
  >(null);
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  // Sin setState antes del await: la pantalla llama a reload() desde su
  // effect de foco y un setState sincrónico ahí viola la regla de efectos.
  const load = useCallback(async () => {
    try {
      const invitations = await repository.listActiveInvitations(serverId);
      if (mountedRef.current) {
        setActiveInvitations(invitations);
        setError(null);
        setIsLoading(false);
      }
    } catch {
      if (mountedRef.current) {
        setError('No se pudieron cargar las invitaciones activas.');
        setIsLoading(false);
      }
    }
  }, [repository, serverId]);

  const revokeInvitation = useCallback(
    async (invitationId: string) => {
      setRevokingInvitationId(invitationId);
      setError(null);
      try {
        await repository.revokeInvitation(serverId, invitationId);
        if (mountedRef.current) {
          setActiveInvitations(current =>
            current.filter(
              invitation => invitation.invitationId !== invitationId,
            ),
          );
        }
      } catch {
        if (mountedRef.current) {
          setError('No se pudo revocar la invitación.');
        }
      } finally {
        if (mountedRef.current) {
          setRevokingInvitationId(null);
        }
      }
    },
    [repository, serverId],
  );

  return {
    activeInvitations,
    isLoading,
    error,
    revokingInvitationId,
    reload: load,
    revokeInvitation,
  };
}
