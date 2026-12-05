import {useCallback, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerMember} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

/** Duraciones que ofrece el silencio, de menor a mayor. */
export const MUTE_DURATIONS = [
  {label: '60 segundos', seconds: 60},
  {label: '5 minutos', seconds: 300},
  {label: '10 minutos', seconds: 600},
  {label: '1 hora', seconds: 3600},
  {label: '1 día', seconds: 86400},
  {label: '1 semana', seconds: 604800},
] as const;

type UseMuteMemberViewModelInput = {
  serverId: string;
  repository: ServerRepository;
  /** Usernames de los miembros silenciados en el servidor. */
  mutedUsernames: ReadonlySet<string>;
  /** Se invoca cuando un miembro quedó silenciado. */
  onMuted?: (member: ServerMember, durationSeconds: number) => void;
  /** Se invoca cuando se levantó el silencio de un miembro. */
  onUnmuted?: (member: ServerMember) => void;
};

/**
 * Flujo de silenciar temporalmente a un miembro: mantiene el miembro pendiente
 * mientras el modal de duración está abierto, el estado de la petición y el
 * mensaje de error. Quitar el silencio se hace de inmediato, sin confirmación.
 */
export function useMuteMemberViewModel({
  serverId,
  repository,
  mutedUsernames,
  onMuted,
  onUnmuted,
}: UseMuteMemberViewModelInput) {
  const [pending, setPending] = useState<ServerMember | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const isMuted = useCallback(
    (member: ServerMember) => mutedUsernames.has(member.username ?? ''),
    [mutedUsernames],
  );

  const openMute = useCallback((member: ServerMember) => {
    setError(null);
    setPending(member);
  }, []);

  const closeMute = useCallback(() => {
    if (isSubmitting) {
      return;
    }
    setError(null);
    setPending(null);
  }, [isSubmitting]);
  const clearError = useCallback(() => setError(null), []);

  const confirmMute = useCallback(
    async (durationSeconds: number, reason?: string) => {
      if (!pending || isSubmitting) {
        return;
      }
      const username = pending.username;
      if (!username) {
        setError('No se pudo identificar al miembro.');
        return;
      }

      setIsSubmitting(true);
      setError(null);
      try {
        await repository.muteMember(
          serverId,
          username,
          durationSeconds,
          reason,
        );
        onMuted?.(pending, durationSeconds);
        setPending(null);
      } catch (caught) {
        setError(
          caught instanceof MemberModerationError
            ? caught.message
            : 'No se pudo silenciar al miembro. Intentá de nuevo.',
        );
      } finally {
        setIsSubmitting(false);
      }
    },
    [isSubmitting, onMuted, pending, repository, serverId],
  );

  const unmute = useCallback(
    async (member: ServerMember) => {
      const username = member.username;
      if (!username) {
        setError('No se pudo identificar al miembro.');
        return;
      }
      setError(null);
      try {
        await repository.unmuteMember(serverId, username);
        onUnmuted?.(member);
      } catch (caught) {
        setError(
          caught instanceof MemberModerationError
            ? caught.message
            : 'No se pudo quitar el silencio. Intentá de nuevo.',
        );
      }
    },
    [onUnmuted, repository, serverId],
  );

  return {
    pending,
    isSubmitting,
    error,
    isMuted,
    openMute,
    closeMute,
    clearError,
    confirmMute,
    unmute,
  };
}
