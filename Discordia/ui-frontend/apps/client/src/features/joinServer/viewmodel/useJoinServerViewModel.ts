import {useCallback, useState} from 'react';

import {ApiError} from '@discordia/api-client';
import {describeHttpStatus} from '@discordia/contracts';

import {
  InvitationBannedError,
  InvitationUnavailableError,
  type JoinServerRepository,
} from '../model/JoinServerRepository';

export function useJoinServerViewModel({
  token,
  repository,
  onJoined,
}: {
  token: string;
  repository: JoinServerRepository;
  onJoined: (serverId: string) => void;
}) {
  const [isJoining, setIsJoining] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const join = useCallback(async () => {
    setIsJoining(true);
    setError(null);
    try {
      const {serverId} = await repository.joinServer(token);
      onJoined(serverId);
    } catch (caught) {
      if (caught instanceof InvitationBannedError) {
        setError(caught.message);
      } else if (caught instanceof InvitationUnavailableError) {
        setError(
          'La invitación no es válida: puede haber vencido o alcanzado su límite de usos.',
        );
      } else if (caught instanceof ApiError) {
        // Cualquier otro estado ya llega traducido por la tabla común.
        setError(describeHttpStatus(caught.status));
      } else {
        setError('No se pudo aceptar la invitación. Intentá nuevamente.');
      }
    } finally {
      setIsJoining(false);
    }
  }, [onJoined, repository, token]);

  return {join, isJoining, error, setError};
}
