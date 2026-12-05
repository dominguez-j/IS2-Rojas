import type {ServerIconCrop} from '@discordia/contracts';

type ServerIconPreview = {
  uri: string;
  crop: ServerIconCrop;
  uploadId?: string;
};

type Previews = Readonly<Record<string, ServerIconPreview>>;
type PreviewHandle = {
  approve(uploadId: string): void;
  clear(): void;
};

const EMPTY: Previews = {};
const PREVIEW_TTL_MS = 5 * 60 * 1000;
const byAccount = new Map<string, Previews>();
const disposals = new WeakMap<ServerIconPreview, () => void>();
const listeners = new Set<() => void>();

export function subscribeToServerIconPreviews(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

export function getServerIconPreviews(username: string | null): Previews {
  return username ? (byAccount.get(username) ?? EMPTY) : EMPTY;
}

function replace(
  username: string,
  serverId: string,
  preview?: ServerIconPreview,
) {
  const next = {...getServerIconPreviews(username)};
  if (preview) next[serverId] = preview;
  else delete next[serverId];
  if (Object.keys(next).length) byAccount.set(username, next);
  else byAccount.delete(username);
  for (const listener of listeners) listener();
}

export function showServerIconPreview(
  username: string,
  serverId: string,
  uri: string,
  crop: ServerIconCrop,
  blob: Blob,
): PreviewHandle {
  const previous = getServerIconPreviews(username)[serverId];
  if (previous) dismissServerIconPreview(previous);
  // La URL de la lista debe sobrevivir al cierre del formulario.
  let objectUrl: string | null = null;
  if (
    uri.startsWith('blob:') &&
    typeof URL !== 'undefined' &&
    typeof URL.createObjectURL === 'function' &&
    typeof URL.revokeObjectURL === 'function'
  ) {
    try {
      objectUrl = URL.createObjectURL(blob);
    } catch {
      // Una vista previa opcional no debe impedir la carga de la imagen.
    }
  }
  let preview: ServerIconPreview = {uri: objectUrl ?? uri, crop};
  const current = () => getServerIconPreviews(username)[serverId] === preview;
  const clear = () => {
    if (!current()) return;
    clearTimeout(expiration);
    replace(username, serverId);
    if (objectUrl) URL.revokeObjectURL(objectUrl);
  };
  const expiration = setTimeout(clear, PREVIEW_TTL_MS);
  disposals.set(preview, clear);
  replace(username, serverId, preview);

  return {
    approve(uploadId) {
      if (!current()) return;
      preview = {...preview, uploadId};
      disposals.set(preview, clear);
      replace(username, serverId, preview);
    },
    clear,
  };
}

export function dismissServerIconPreview(preview: ServerIconPreview) {
  disposals.get(preview)?.();
}
