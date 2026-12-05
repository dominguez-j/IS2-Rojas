import type {AvatarCrop} from './users';

/**
 * Recorte del ícono: misma convención que el de la foto de perfil (dimensiones declaradas y un
 * círculo en escala 0..10000), así se reutilizan el editor y el `Avatar` con `crop`.
 */
export type ServerIconCrop = AvatarCrop;

/**
 * Ícono vigente de un servidor (`ServerIconResponse` de server-service). Las URLs son firmadas y
 * vencen en `urlsExpireAt`. En `GET /servers/icons` solo se firma la miniatura, o el original
 * mientras no haya miniatura.
 */
export type ServerIconResponse = {
  serverId: string;
  uploadId: string;
  imageUrl: string | null;
  thumbnailUrl: string | null;
  crop: ServerIconCrop;
  urlsExpireAt: string;
};

/** Respuesta de `GET /servers/icons`: los servidores sin ícono no aparecen. */
export type ServerIconsResponse = {icons: ServerIconResponse[]};

/** Body de `POST /servers/{id}/icon/uploads`: el archivo se declara, no viaja en este pedido. */
export type RequestServerIconUploadRequest = {
  contentType: string;
  sizeBytes: number;
  crop: ServerIconCrop;
};

/**
 * Respuesta de `POST /servers/{id}/icon/uploads`: el intento queda `PENDING` y el archivo se
 * sube con `upload` directo al bucket. Los `headers` van tal cual: la firma los incluye.
 */
export type ServerIconUploadResponse = {
  uploadId: string;
  status: 'PENDING';
  upload: {
    url: string;
    method: 'PUT';
    headers: Record<string, string>;
    expiresAt: string;
  };
};

export type ServerIconUploadStatus =
  'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED' | 'CANCELLED' | 'DISCARDED';

/** Respuesta de `GET /servers/{id}/icon/uploads/{uploadId}`. */
export type ServerIconUploadStatusResponse = {
  uploadId: string;
  status: ServerIconUploadStatus;
  /** Es el ícono que se muestra. */
  current: boolean;
  thumbnailState: 'PENDING' | 'AVAILABLE' | 'FAILED';
  rejectionReason: string | null;
};

/** Body de `PATCH /servers/{id}/icon`: nuevo recorte del ícono que el cliente está viendo. */
export type UpdateServerIconRequest = {
  uploadId: string;
  crop: ServerIconCrop;
};

/** 422 cuando el tipo declarado no es PNG, JPEG ni WebP. */
export const SERVER_ICON_IMAGE_FORMAT_TYPE =
  'urn:discordia:problem:server-icon-image-format';
/** 422 cuando el recorte no entra en la imagen declarada. */
export const SERVER_ICON_CROP_TYPE = 'urn:discordia:problem:server-icon-crop';
/** 413 cuando el archivo supera los 5 MB. */
export const SERVER_ICON_IMAGE_TOO_LARGE_TYPE =
  'urn:discordia:problem:server-icon-image-too-large';
