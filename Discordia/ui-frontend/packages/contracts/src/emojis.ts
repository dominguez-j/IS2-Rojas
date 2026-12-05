/** Estado de un emoji mientras el servicio de imágenes valida su archivo. */
export type ServerEmojiStatus = 'PENDING' | 'AVAILABLE' | 'REJECTED';

/** Emoji personalizado de un servidor (`ServerEmojiResponse` de server-service). */
export type ServerEmojiResponse = {
  emojiId: string;
  /** Se escribe en el mensaje como `:nombre:`. */
  name: string;
  /** `PENDING` y `REJECTED` solo los ve quien gestiona emojis. */
  status: ServerEmojiStatus;
  /** URL firmada de lectura, con vencimiento; `null` mientras no hay imagen validada. */
  imageUrl: string | null;
  /**
   * `false` si no se puede usar en contenido nuevo (pendiente, rechazado o eliminado). Un
   * eliminado conserva `imageUrl` para que el contenido histórico lo siga mostrando.
   */
  available: boolean;
  /** Motivo del servicio de imágenes (p. ej. `INVALID_IMAGE_FORMAT`) si fue rechazado. */
  rejectionReason: string | null;
  createdBy: string;
  createdAt: string;
};

/** Respuesta de `GET /servers/{id}/emojis`. */
export type ServerEmojisResponse = {
  emojis: ServerEmojiResponse[];
  /** Lugares ocupados: disponibles más pendientes. */
  used: number;
  capacity: number;
  /** El viewer tiene `manage_emojis` (o es propietario) y puede cargar o eliminar. */
  canManage: boolean;
};

/** Body de `POST /servers/{id}/emojis`: el archivo se declara, no viaja en este pedido. */
export type RequestEmojiUploadRequest = {
  name: string;
  contentType: string;
  sizeBytes: number;
};

/**
 * Respuesta de `POST /servers/{id}/emojis`: el emoji queda `PENDING` y el archivo se sube con
 * `upload` directo al bucket. Los `headers` hay que mandarlos tal cual: la firma los incluye.
 */
export type EmojiUploadResponse = {
  emoji: ServerEmojiResponse;
  upload: {
    url: string;
    method: 'PUT';
    headers: Record<string, string>;
    expiresAt: string;
  };
};

/** Formatos aceptados; el servicio de imágenes además comprueba los bytes reales. */
export const EMOJI_MIME_TYPES = [
  'image/png',
  'image/webp',
  'image/gif',
] as const;
export type EmojiMimeType = (typeof EMOJI_MIME_TYPES)[number];

export const EMOJI_MAX_BYTES = 5 * 1024 * 1024;
export const EMOJI_NAME_MIN_LENGTH = 2;
export const EMOJI_NAME_MAX_LENGTH = 32;

const EMOJI_NAME_PATTERN = new RegExp(
  `^[A-Za-z0-9_]{${EMOJI_NAME_MIN_LENGTH},${EMOJI_NAME_MAX_LENGTH}}$`,
);

/** Mismo formato que valida `ServerEmoji.validName`: sin espacios porque viaja como `:nombre:`. */
export function isValidEmojiName(name: string): boolean {
  return EMOJI_NAME_PATTERN.test(name.trim());
}

/** 409 por nombre repetido entre los emojis vigentes. */
export const EMOJI_NAME_TAKEN_TYPE = 'urn:discordia:problem:emoji-name-taken';
/** 409 cuando el servidor no tiene lugares libres. */
export const EMOJI_CAPACITY_EXCEEDED_TYPE =
  'urn:discordia:problem:emoji-capacity-exceeded';
/** 422 cuando el tipo declarado no es PNG, WebP ni GIF. */
export const EMOJI_IMAGE_FORMAT_TYPE =
  'urn:discordia:problem:emoji-image-format';
/** 413 cuando el archivo declarado supera los 5 MiB. */
export const EMOJI_IMAGE_TOO_LARGE_TYPE =
  'urn:discordia:problem:emoji-image-too-large';
