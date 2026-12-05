import type {
  ServerIconCrop,
  ServerIconUploadStatus,
} from '@discordia/contracts';

/** Ícono vigente de un servidor, con las URLs firmadas y su vencimiento (epoch ms). */
export type ServerIcon = {
  serverId: string;
  uploadId: string;
  /** Original; nulo en la lista de íconos cuando hay miniatura. */
  imageUrl: string | null;
  thumbnailUrl: string | null;
  crop: ServerIconCrop;
  expiresAt: number;
};

/** Archivo elegido para el ícono, con el recorte confirmado en el editor. */
export type ServerIconImage = {
  mimeType: 'image/png' | 'image/jpeg' | 'image/webp';
  blob: Blob;
  crop: ServerIconCrop;
};

export type ServerIconUploadState = {
  status: ServerIconUploadStatus;
  current: boolean;
  rejectionReason: string | null;
};

/**
 * Cambio de ícono que se aplica al guardar los ajustes: subir uno nuevo, ajustar el recorte del
 * vigente o quitarlo.
 */
export type ServerIconChange =
  | {kind: 'upload'; image: ServerIconImage}
  | {kind: 'crop'; uploadId: string; crop: ServerIconCrop}
  | {kind: 'remove'};

/** Rechazo de una operación del ícono con el motivo ya traducido para mostrar. */
export class ServerIconError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ServerIconError';
  }
}

/** URL para mostrar el ícono chico: la miniatura si está, si no el original. */
export function serverIconDisplayUrl(icon: ServerIcon): string | null {
  return icon.thumbnailUrl ?? icon.imageUrl;
}
