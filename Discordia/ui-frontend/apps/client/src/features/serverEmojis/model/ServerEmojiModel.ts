import {
  EMOJI_MAX_BYTES,
  EMOJI_MIME_TYPES,
  EMOJI_NAME_MAX_LENGTH,
  EMOJI_NAME_MIN_LENGTH,
  isValidEmojiName,
} from '@discordia/contracts';
import type {EmojiMimeType, ServerEmojiStatus} from '@discordia/contracts';
import type {CustomEmojiOption} from '@discordia/design-system';
import type {MessageMention} from '../../server/model/ServerModel';

export type ServerEmoji = {
  id: string;
  name: string;
  status: ServerEmojiStatus;
  /** URL de lectura firmada (vence); `null` mientras el archivo no fue validado. */
  imageUrl: string | null;
  /** Se puede usar en contenido nuevo. Un eliminado queda en `false` pero conserva su imagen. */
  available: boolean;
  /** Motivo del servicio de imágenes cuando fue rechazado. */
  rejectionReason: string | null;
};

export type ServerEmojiCatalog = {
  emojis: ServerEmoji[];
  used: number;
  capacity: number;
  canManage: boolean;
};

/**
 * Imagen elegida para cargar: `uri` para la vista previa y `blob` con los bytes que se suben.
 * El tamaño sale del `blob`, porque server-service lo exige para firmar la carga.
 */
export type EmojiUploadFile = {
  uri: string;
  fileName: string;
  mimeType: EmojiMimeType;
  sizeBytes: number;
  blob: Blob;
};

export type PickEmojiImageResult =
  | {ok: true; file: EmojiUploadFile}
  | {
      ok: false;
      reason:
        | 'canceled'
        | 'permission-denied'
        | 'unsupported-format'
        | 'file-too-large';
    };

/**
 * Un emoji viaja en el texto del mensaje como `<:nombre:id>`: el id fija la imagen
 * aunque después se cargue otro con el mismo nombre, y el nombre deja leer el texto
 * en clientes que no lo resuelven.
 */
const TOKEN_PATTERN = /<:([A-Za-z0-9_]{2,32}):([0-9a-fA-F-]{36})>/g;

export function emojiToken(emoji: Pick<ServerEmoji, 'id' | 'name'>): string {
  return `<:${emoji.name}:${emoji.id}>`;
}

/** Opciones del selector: solo los vigentes, que insertan `:nombre:` en el borrador. */
export function toEmojiOptions(
  emojis: readonly ServerEmoji[],
): CustomEmojiOption[] {
  return emojis.flatMap(emoji =>
    emoji.available && emoji.imageUrl
      ? [
          {
            id: emoji.id,
            name: emoji.name,
            imageUrl: emoji.imageUrl,
            value: `:${emoji.name}:`,
          },
        ]
      : [],
  );
}

const SHORTCODE_PATTERN = /:([A-Za-z0-9_]{2,32}):/g;

function availableByName(
  emojis: readonly ServerEmoji[],
): Map<string, ServerEmoji> {
  return new Map(
    emojis
      .filter(emoji => emoji.available)
      .map(emoji => [emoji.name.toLowerCase(), emoji]),
  );
}

/**
 * El borrador muestra `:nombre:` (el token `<:nombre:id>` no se lee bien en un input) y al
 * enviar o editar se pasa a token con el emoji vigente de ese nombre. Los tokens que ya
 * estaban en el texto se dejan como están, y un `:nombre:` sin emoji vigente queda texto.
 */
export function encodeEmojiShortcodes(
  text: string,
  emojis: readonly ServerEmoji[],
): string {
  const byName = availableByName(emojis);
  if (byName.size === 0) return text;
  const encodeSegment = (segment: string) =>
    segment.replace(SHORTCODE_PATTERN, (shortcode, name: string) => {
      const emoji = byName.get(name.toLowerCase());
      return emoji ? emojiToken(emoji) : shortcode;
    });
  let result = '';
  let last = 0;
  for (const match of text.matchAll(TOKEN_PATTERN)) {
    const index = match.index ?? 0;
    result += encodeSegment(text.slice(last, index)) + match[0];
    last = index + match[0].length;
  }
  return result + encodeSegment(text.slice(last));
}

/**
 * Inversa de `encodeEmojiShortcodes` para editar un mensaje. Solo se abrevia el token cuyo
 * `:nombre:` vuelve al mismo emoji: uno eliminado, o reemplazado por otro con el mismo
 * nombre, queda como token para que guardar la edición no le cambie la imagen.
 */
export function decodeEmojiTokens(
  text: string,
  emojis: readonly ServerEmoji[],
): string {
  const byName = availableByName(emojis);
  return text.replace(TOKEN_PATTERN, (token, name: string, id: string) =>
    byName.get(name.toLowerCase())?.id.toLowerCase() === id.toLowerCase()
      ? `:${name}:`
      : token,
  );
}

export type MessageSegment =
  | {kind: 'text'; text: string}
  | {kind: 'emoji'; name: string; emoji: ServerEmoji | null}
  | {kind: 'mention'; mention: MessageMention};

/**
 * Parte el texto en tramos de texto, emojis y menciones. Los emojis se resuelven contra todos
 * los del servidor, incluidos los eliminados, para no alterar mensajes históricos. Las
 * menciones salen de la metadata que resolvió messaging-service: un `@texto` que el backend no
 * reconoció queda como texto plano.
 */
export function splitMessageEmojis(
  text: string,
  emojis: readonly ServerEmoji[],
  mentions: readonly MessageMention[] = [],
): MessageSegment[] {
  const byId = new Map(
    emojis
      .filter(emoji => emoji.imageUrl !== null)
      .map(emoji => [emoji.id.toLowerCase(), emoji]),
  );
  const segments: MessageSegment[] = [];
  let last = 0;
  for (const match of text.matchAll(TOKEN_PATTERN)) {
    const index = match.index ?? 0;
    if (index > last) {
      segments.push(...splitTextMentions(text.slice(last, index), mentions));
    }
    segments.push({
      kind: 'emoji',
      name: match[1] ?? '',
      emoji: byId.get((match[2] ?? '').toLowerCase()) ?? null,
    });
    last = index + match[0].length;
  }
  if (last < text.length) {
    segments.push(...splitTextMentions(text.slice(last), mentions));
  }
  return segments;
}

const MENTION_TARGETS = new Set(['user', 'role', 'everyone']);

function splitTextMentions(
  text: string,
  mentions: readonly MessageMention[],
): MessageSegment[] {
  if (mentions.length === 0 || !text.includes('@')) {
    return text ? [{kind: 'text', text}] : [];
  }
  const byTarget = [...mentions]
    .filter(mention => MENTION_TARGETS.has(mention.kind))
    .sort((a, b) => b.target.length - a.target.length);
  const segments: MessageSegment[] = [];
  let last = 0;
  let index = 0;
  while (index < text.length) {
    const at = text.indexOf('@', index);
    if (at === -1) break;
    if (at > 0 && isWordCharacter(text[at - 1] ?? '')) {
      index = at + 1;
      continue;
    }
    const mention = byTarget.find(candidate =>
      matchesMention(text, at + 1, candidate.target),
    );
    if (!mention) {
      index = at + 1;
      continue;
    }
    if (at > last) {
      segments.push({kind: 'text', text: text.slice(last, at)});
    }
    segments.push({kind: 'mention', mention});
    index = at + 1 + mention.target.length;
    last = index;
  }
  if (last < text.length) {
    segments.push({kind: 'text', text: text.slice(last)});
  }
  return segments;
}

function matchesMention(text: string, start: number, target: string): boolean {
  if (!target) return false;
  if (
    text.slice(start, start + target.length).toLowerCase() !==
    target.toLowerCase()
  ) {
    return false;
  }
  const end = start + target.length;
  return end === text.length || !isWordCharacter(text[end] ?? '');
}

function isWordCharacter(character: string): boolean {
  return /[a-z0-9._-]/i.test(character);
}

export function isSupportedEmojiMimeType(
  mimeType: string | null,
): mimeType is EmojiMimeType {
  return (
    mimeType !== null &&
    (EMOJI_MIME_TYPES as readonly string[]).includes(mimeType)
  );
}

const MIME_BY_EXTENSION: Record<string, EmojiMimeType> = {
  png: 'image/png',
  webp: 'image/webp',
  gif: 'image/gif',
};

/** Tipo del archivo por su mime o, si el sistema no lo informa, por la extensión. */
export function emojiMimeType(
  fileName: string,
  mimeType: string | null,
): EmojiMimeType | null {
  if (mimeType) {
    return isSupportedEmojiMimeType(mimeType) ? mimeType : null;
  }
  const extension = fileName.split('.').pop()?.toLowerCase() ?? '';
  return MIME_BY_EXTENSION[extension] ?? null;
}

export const EMOJI_NAME_HINT = `Entre ${EMOJI_NAME_MIN_LENGTH} y ${EMOJI_NAME_MAX_LENGTH} letras, números o guiones bajos, sin espacios.`;

/**
 * Validación previa a la carga, con los mismos límites que server-service. El backend
 * vuelve a validar (también la firma de los bytes), así que esto solo evita un viaje.
 */
export function validateEmojiUpload(
  name: string,
  file: EmojiUploadFile | null,
  catalog: ServerEmojiCatalog | null,
): string | null {
  if (!file) return 'Elegí una imagen PNG, WebP o GIF.';
  if (!isValidEmojiName(name)) return `Nombre inválido. ${EMOJI_NAME_HINT}`;
  if (file.sizeBytes > EMOJI_MAX_BYTES)
    return 'La imagen debe pesar como máximo 5 MB.';
  if (catalog) {
    const taken = catalog.emojis.some(
      emoji =>
        (emoji.available || emoji.status === 'PENDING') &&
        emoji.name.toLowerCase() === name.trim().toLowerCase(),
    );
    if (taken) return 'Ya hay un emoji con ese nombre en el servidor.';
    if (catalog.used >= catalog.capacity) {
      return 'El servidor no tiene lugares libres para otro emoji.';
    }
  }
  return null;
}

const REJECTION_MESSAGES: Record<string, string> = {
  INVALID_IMAGE_FORMAT: 'el archivo no es una imagen PNG, WebP o GIF real',
  INVALID_IMAGE_STRUCTURE: 'la imagen está dañada',
  SIZE_OUT_OF_RANGE: 'la imagen pesa más de 5 MB',
  DIMENSIONS_OUT_OF_RANGE: 'la imagen es demasiado grande',
  PIXEL_COUNT_OUT_OF_RANGE: 'la imagen es demasiado grande',
};

/** Motivo de rechazo del servicio de imágenes en castellano; el código nunca se muestra. */
export function describeEmojiRejection(reason: string | null): string {
  return (
    (reason && REJECTION_MESSAGES[reason]) ?? 'la imagen no pasó la validación'
  );
}
