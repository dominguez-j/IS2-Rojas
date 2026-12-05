import {useEffect, useState} from 'react';

import {serverIconDisplayUrl, type ServerIcon} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';
import {subscribeToServerIconChanges} from '../model/serverIconChanges';
import {getServerIconPreviews} from '../model/serverIconPreviews';

/** Se vuelve a pedir un poco antes del vencimiento para no mostrar una URL ya inválida. */
const REFRESH_MARGIN_MS = 60_000;
const MIN_REFRESH_MS = 30_000;
/** Reintento tras una carga fallida. */
const RETRY_MS = 60_000;
const APPROVED_ICON_RETRY_MS = 5_000;

function nextRefreshDelay(icons: ServerIcon[], now: number): number | null {
  const expiries = icons.map(icon => icon.expiresAt).filter(Number.isFinite);
  if (expiries.length === 0) return null;
  return Math.max(
    MIN_REFRESH_MS,
    Math.min(...expiries) - now - REFRESH_MARGIN_MS,
  );
}

/**
 * Íconos de los servidores del usuario, indexados por servidor. Se piden aparte de la lista de
 * servidores (que se cachea en disco) porque sus URLs firmadas vencen: se recargan cuando cambia
 * el conjunto de servidores, cuando los ajustes avisan un cambio y antes de que venzan. Si la
 * carga falla se conservan los íconos anteriores y la barra muestra las iniciales.
 */
export function useServerIcons(
  repository: ServerIconRepository | null,
  serverIds: readonly string[],
  username: string | null = null,
): Record<string, ServerIcon> {
  const [icons, setIcons] = useState<Record<string, ServerIcon>>({});
  const serverKey = [...serverIds].sort().join(',');

  useEffect(() => {
    if (!repository || !serverKey) return;
    let cancelled = false;
    let request = 0;
    let timer: ReturnType<typeof setTimeout> | null = null;
    const ids = serverKey.split(',');

    const schedule = (delay: number | null) => {
      if (timer) clearTimeout(timer);
      timer = delay === null ? null : setTimeout(load, delay);
    };
    // Cada carga reemplaza a la anterior: una respuesta vieja que llega tarde se descarta.
    function load() {
      const current = ++request;
      repository!.listIcons().then(
        list => {
          if (cancelled || current !== request) return;
          const byId = Object.fromEntries(
            list.map(icon => [icon.serverId, icon]),
          );
          setIcons(byId);
          const previews = getServerIconPreviews(username);
          const waiting = ids.some(id => {
            const uploadId = previews[id]?.uploadId;
            const icon = byId[id];
            return (
              uploadId &&
              (!icon ||
                icon.uploadId !== uploadId ||
                !serverIconDisplayUrl(icon))
            );
          });
          schedule(
            waiting
              ? APPROVED_ICON_RETRY_MS
              : nextRefreshDelay(list, Date.now()),
          );
        },
        () => {
          if (cancelled || current !== request) return;
          schedule(RETRY_MS);
        },
      );
    }

    load();
    const unsubscribe = subscribeToServerIconChanges(load);
    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
      unsubscribe();
    };
  }, [repository, serverKey, username]);

  return icons;
}
