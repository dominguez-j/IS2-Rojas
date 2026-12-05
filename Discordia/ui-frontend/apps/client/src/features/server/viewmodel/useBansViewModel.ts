import {useCallback, useEffect, useRef, useState} from 'react';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerBan} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';

type BansViewModelInput = {
  serverId: string;
  repository: ServerRepository;
};

/**
 * Listado de bans vigentes con el levantamiento por fila. Cargar la lista y
 * levantar un ban son las dos acciones de la pestaña, y ambas exigen
 * `ban_members` (o ser propietario): server-service lo verifica en el caso de
 * uso, así que acá no se filtra nada del lado del cliente.
 */
export function useBansViewModel({serverId, repository}: BansViewModelInput) {
  const [bans, setBans] = useState<ServerBan[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);
  const [unbanningUsername, setUnbanningUsername] = useState<string | null>(
    null,
  );
  const mountedRef = useRef(true);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  // Sin setState antes del await: la pantalla llama a reload() desde su
  // effect de montaje y un setState sincrónico ahí viola la regla de efectos.
  const load = useCallback(async () => {
    try {
      const bans = await repository.listBans(serverId);
      if (mountedRef.current) {
        setBans(bans);
        setError(null);
        setIsLoading(false);
      }
    } catch (caught) {
      if (mountedRef.current) {
        setError(
          caught instanceof MemberModerationError
            ? caught.message
            : 'No se pudieron cargar los baneos. Intentá de nuevo.',
        );
        setIsLoading(false);
      }
    }
  }, [repository, serverId]);

  const unban = useCallback(
    async (username: string) => {
      setUnbanningUsername(username);
      setError(null);
      setSuccess(null);
      try {
        await repository.unbanMember(serverId, username);
        if (mountedRef.current) {
          setBans(current => current.filter(ban => ban.username !== username));
          setSuccess(`Ban levantado a @${username}.`);
        }
      } catch (caught) {
        if (mountedRef.current) {
          setError(
            caught instanceof MemberModerationError
              ? caught.message
              : 'No se pudo levantar el ban. Intentá de nuevo.',
          );
        }
      } finally {
        if (mountedRef.current) {
          setUnbanningUsername(null);
        }
      }
    },
    [repository, serverId],
  );

  return {
    bans,
    isLoading,
    error,
    success,
    unbanningUsername,
    reload: load,
    unban,
  };
}
