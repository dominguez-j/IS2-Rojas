import {pickAvatarImage} from '@discordia/design-system';
import type {PickedAvatarImage} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

import {inspectAvatarBytes} from '../../profile/model/AvatarImageValidation';
import {blobBytes} from '../../../shared/cache/blobBytes';

export type ServerIconPick =
  | {status: 'picked'; image: PickedAvatarImage; crop: AvatarCrop}
  | {status: 'canceled'}
  | {status: 'error'; message: string};

/**
 * Abre el selector de imágenes para el ícono de un servidor. Devuelve la imagen con un recorte
 * inicial centrado que abarca toda la imagen, listo para abrir el editor de recorte.
 */
export async function pickServerIconImage(): Promise<ServerIconPick> {
  const result = await pickAvatarImage(async ({blob, mimeType}) => {
    const bytes = await blobBytes(blob);
    return bytes.length === blob.size
      ? inspectAvatarBytes(bytes, mimeType)
      : 'unsupported-format';
  });
  if (result.ok) {
    const {image} = result;
    if (!image.width || !image.height) {
      return {
        status: 'error',
        message: 'No fue posible obtener el tamaño de la imagen.',
      };
    }
    return {
      status: 'picked',
      image,
      crop: {
        width: image.width,
        height: image.height,
        centerX: 5000,
        centerY: 5000,
        radius: 10000,
      },
    };
  }
  switch (result.reason) {
    case 'permission-denied':
      return {
        status: 'error',
        message: 'Necesitamos permiso para acceder a tus fotos.',
      };
    case 'unsupported-format':
      return {
        status: 'error',
        message: 'Solo se permiten imágenes PNG, JPG o WEBP.',
      };
    case 'file-too-large':
      return {status: 'error', message: 'La imagen no puede superar los 5 MB.'};
    case 'dimensions-too-large':
      return {
        status: 'error',
        message:
          'La imagen puede tener hasta 8192 píxeles por lado y 15 millones de píxeles en total.',
      };
    case 'empty-file':
      return {status: 'error', message: 'La imagen seleccionada está vacía.'};
    default:
      return {status: 'canceled'};
  }
}
