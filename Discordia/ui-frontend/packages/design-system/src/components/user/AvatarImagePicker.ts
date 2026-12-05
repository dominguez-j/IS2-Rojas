import type {AvatarCrop} from '@discordia/contracts';

export type PickedAvatarImage = {
  uri: string;
  fileName: string;
  mimeType: 'image/png' | 'image/jpeg' | 'image/webp';
  blob: Blob;
  width?: number;
  height?: number;
  crop?: AvatarCrop;
};

export type AvatarInspectionFailure =
  'unsupported-format' | 'dimensions-too-large';

export type AvatarSelectionValidator = (
  image: Pick<PickedAvatarImage, 'blob' | 'mimeType'>,
) => Promise<AvatarInspectionFailure | null>;

export type PickAvatarImageResult =
  | {ok: true; image: PickedAvatarImage}
  | {
      ok: false;
      reason:
        | 'canceled'
        | 'permission-denied'
        | 'file-too-large'
        | 'empty-file'
        | AvatarInspectionFailure;
    };

/** Formatos de foto de perfil permitidos. */
export const AVATAR_EXTENSIONS = ['jpg', 'jpeg', 'png', 'webp'] as const;
export const AVATAR_MIME_TYPES = [
  'image/jpeg',
  'image/png',
  'image/webp',
] as const;

/** Tamaño máximo de la foto de perfil: 5 MB. */
export const AVATAR_MAX_BYTES = 5_000_000;

const AVATAR_MAX_DIMENSION = 8_192;
const AVATAR_MAX_PIXELS = 15_000_000;

export function isSupportedAvatarDimensions(
  width: number,
  height: number,
): boolean {
  return (
    Number.isInteger(width) &&
    Number.isInteger(height) &&
    width > 0 &&
    height > 0 &&
    width <= AVATAR_MAX_DIMENSION &&
    height <= AVATAR_MAX_DIMENSION &&
    width * height <= AVATAR_MAX_PIXELS
  );
}

const mimeByExtension: Record<string, PickedAvatarImage['mimeType']> = {
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
};

export function avatarContentType(
  fileName: string,
  mimeType: string | null,
): PickedAvatarImage['mimeType'] | null {
  const extension = fileName.split('.').pop()?.toLowerCase() ?? '';
  const byExtension = mimeByExtension[extension];
  if (fileName && !(AVATAR_EXTENSIONS as readonly string[]).includes(extension))
    return null;
  if (mimeType && !(AVATAR_MIME_TYPES as readonly string[]).includes(mimeType))
    return null;
  if (byExtension && mimeType && byExtension !== mimeType) return null;
  return (mimeType || byExtension || null) as
    PickedAvatarImage['mimeType'] | null;
}

export function isSupportedAvatarFormat(
  fileName: string,
  mimeType: string | null,
): boolean {
  return avatarContentType(fileName, mimeType) !== null;
}

/**
 * El tamaño se mide sobre los bytes cargados, no sobre metadatos opcionales.
 */
export function isSupportedAvatarSize(sizeBytes: number | null): boolean {
  return sizeBytes !== null && sizeBytes > 0 && sizeBytes <= AVATAR_MAX_BYTES;
}
