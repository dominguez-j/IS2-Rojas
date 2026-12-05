import {useCallback, useEffect, useRef, useState} from 'react';

import {ServerIconError} from '../model/ServerIconModel';
import type {ServerIcon, ServerIconChange} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';
import {notifyServerIconChanged} from '../model/serverIconChanges';
import {uploadServerIcon} from '../model/uploadServerIcon';
import type {ServerIconApplyResult} from '../model/uploadServerIcon';

export type {ServerIconApplyResult};

/**
 * Ícono del servidor en los ajustes: lo carga con el original firmado (el editor de recorte lo
 * necesita) y aplica el cambio que se guarda. Una carga nueva espera la aprobación del servicio
 * de imágenes antes de mostrarse; cada cambio avisa a la barra de servidores.
 */
export function useServerIconSettings(
  repository: ServerIconRepository | null,
  serverId: string | null,
) {
  const [icon, setIcon] = useState<ServerIcon | null>(null);
  const [loadedFor, setLoadedFor] = useState<string | null>(null);
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  // Al cambiar de servidor se descarta el ícono anterior en el render, no en un effect.
  if (loadedFor !== serverId) {
    setLoadedFor(serverId);
    setIcon(null);
  }

  const reload = useCallback(async () => {
    if (!repository || !serverId) return;
    try {
      const loaded = await repository.getIcon(serverId);
      if (mounted.current) setIcon(loaded);
    } catch {
      // Se conserva lo que había: el próximo guardado vuelve a intentar.
    }
  }, [repository, serverId]);

  useEffect(() => {
    if (!repository || !serverId) return;
    let cancelled = false;
    // Sin ícono cargado el picker muestra las iniciales y se puede subir uno nuevo.
    repository.getIcon(serverId).then(
      loaded => {
        if (!cancelled) setIcon(loaded);
      },
      () => undefined,
    );
    return () => {
      cancelled = true;
    };
  }, [repository, serverId]);

  const apply = useCallback(
    async (change: ServerIconChange): Promise<ServerIconApplyResult> => {
      if (!repository || !serverId) {
        return {
          status: 'failed',
          message: 'No se pudo guardar el ícono del servidor.',
        };
      }
      try {
        if (change.kind === 'remove') {
          await repository.removeIcon(serverId);
          if (mounted.current) setIcon(null);
          notifyServerIconChanged(serverId);
          return {status: 'applied'};
        }
        if (change.kind === 'crop') {
          const updated = await repository.updateCrop(
            serverId,
            change.uploadId,
            change.crop,
          );
          if (mounted.current) setIcon(updated);
          notifyServerIconChanged(serverId);
          return {status: 'applied'};
        }
        return await uploadServerIcon(
          repository,
          serverId,
          change.image,
          async () => {
            await reload();
            notifyServerIconChanged(serverId);
          },
        );
      } catch (error) {
        return {
          status: 'failed',
          message:
            error instanceof ServerIconError
              ? error.message
              : 'No se pudo guardar el ícono del servidor. Intentá de nuevo.',
        };
      }
    },
    [repository, serverId, reload],
  );

  return {icon, apply};
}
