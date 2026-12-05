import {useEffect, useMemo, useSyncExternalStore} from 'react';

import type {ServerSummary} from '../../server/model/ServerModel';
import {serverIconDisplayUrl} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';
import {
  dismissServerIconPreview,
  getServerIconPreviews,
  subscribeToServerIconPreviews,
} from '../model/serverIconPreviews';
import {useServerIcons} from './useServerIcons';

/** Completa la lista de servidores con el ícono vigente de cada uno, para la barra lateral. */
export function useServerIconsInSummaries(
  repository: ServerIconRepository | null,
  servers: ServerSummary[],
  username: string | null = null,
): ServerSummary[] {
  const serverIds = useMemo(() => servers.map(server => server.id), [servers]);
  const icons = useServerIcons(repository, serverIds, username);
  const previews = useSyncExternalStore(
    subscribeToServerIconPreviews,
    () => getServerIconPreviews(username),
    () => getServerIconPreviews(null),
  );

  useEffect(() => {
    for (const serverId of serverIds) {
      const preview = previews[serverId];
      const icon = icons[serverId];
      if (
        preview?.uploadId &&
        icon?.uploadId === preview.uploadId &&
        serverIconDisplayUrl(icon)
      ) {
        dismissServerIconPreview(preview);
      }
    }
  }, [icons, previews, serverIds]);
  return useMemo(
    () =>
      servers.map(server => {
        const icon = icons[server.id];
        const photo = icon ? serverIconDisplayUrl(icon) : null;
        if (icon && photo) return {...server, photo, photoCrop: icon.crop};
        const preview = previews[server.id];
        return preview
          ? {...server, photo: preview.uri, photoCrop: preview.crop}
          : icon
            ? {...server, photo: null, photoCrop: icon.crop}
            : server;
      }),
    [servers, icons, previews],
  );
}
