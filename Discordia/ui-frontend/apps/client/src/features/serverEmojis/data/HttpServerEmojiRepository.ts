import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  EMOJI_CAPACITY_EXCEEDED_TYPE,
  EMOJI_IMAGE_FORMAT_TYPE,
  EMOJI_IMAGE_TOO_LARGE_TYPE,
  EMOJI_NAME_TAKEN_TYPE,
  describeHttpStatus,
  isProblemType,
} from '@discordia/contracts';
import type {
  EmojiUploadResponse,
  RequestEmojiUploadRequest,
  ServerEmojiResponse,
  ServerEmojisResponse,
} from '@discordia/contracts';

import {ServerEmojiError} from '../model/ServerEmojiErrors';
import type {
  EmojiUploadFile,
  ServerEmoji,
  ServerEmojiCatalog,
} from '../model/ServerEmojiModel';
import {EMOJI_NAME_HINT} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';

function toEmoji(response: ServerEmojiResponse): ServerEmoji {
  return {
    id: response.emojiId,
    name: response.name,
    status: response.status,
    imageUrl: response.imageUrl,
    available: response.available,
    rejectionReason: response.rejectionReason,
  };
}

function mapUploadError(error: unknown): unknown {
  if (!(error instanceof ApiError)) return error;
  if (isProblemType(error.body, EMOJI_NAME_TAKEN_TYPE)) {
    return new ServerEmojiError(
      'Ya hay un emoji con ese nombre en el servidor.',
    );
  }
  if (isProblemType(error.body, EMOJI_CAPACITY_EXCEEDED_TYPE)) {
    return new ServerEmojiError(
      'El servidor no tiene lugares libres para otro emoji.',
    );
  }
  if (isProblemType(error.body, EMOJI_IMAGE_FORMAT_TYPE)) {
    return new ServerEmojiError(
      'El archivo tiene que ser una imagen PNG, WebP o GIF.',
    );
  }
  if (isProblemType(error.body, EMOJI_IMAGE_TOO_LARGE_TYPE)) {
    return new ServerEmojiError('La imagen debe pesar como máximo 5 MB.');
  }
  if (error.status === 422) {
    return new ServerEmojiError(`Nombre inválido. ${EMOJI_NAME_HINT}`);
  }
  return mapCommonError(error);
}

function mapCommonError(error: unknown): unknown {
  if (!(error instanceof ApiError)) return error;
  if (error.status === 403) {
    return new ServerEmojiError(
      'No tenés permiso para gestionar los emojis de este servidor.',
    );
  }
  if (error.status === 404) {
    return new ServerEmojiError('El emoji ya no existe.');
  }
  if (error.status === 503) {
    return new ServerEmojiError(
      'No se pueden guardar imágenes en este momento. Probá más tarde.',
    );
  }
  return new ServerEmojiError(describeHttpStatus(error.status));
}

/**
 * Emojis del servidor. La carga va en dos pasos: server-service reserva el emoji y firma la
 * subida, y el archivo va con `PUT` directo al bucket, sin pasar por el gateway. El servicio
 * de imágenes lo valida después; hasta entonces el emoji queda `PENDING`.
 */
export class HttpServerEmojiRepository implements ServerEmojiRepository {
  constructor(
    private readonly apiClient: ApiClient,
    private readonly fetchFn: typeof fetch = (input, init) =>
      fetch(input, init),
  ) {}

  async listEmojis(serverId: string): Promise<ServerEmojiCatalog> {
    const response = await this.apiClient.request<ServerEmojisResponse>(
      Endpoints.servers.emojis(serverId),
    );
    return {
      emojis: response.emojis.map(toEmoji),
      used: response.used,
      capacity: response.capacity,
      canManage: response.canManage,
    };
  }

  async uploadEmoji(
    serverId: string,
    name: string,
    file: EmojiUploadFile,
  ): Promise<ServerEmoji> {
    const body: RequestEmojiUploadRequest = {
      name: name.trim(),
      contentType: file.mimeType,
      sizeBytes: file.sizeBytes,
    };
    let ticket: EmojiUploadResponse;
    try {
      ticket = await this.apiClient.request<EmojiUploadResponse>(
        Endpoints.servers.emojis(serverId),
        {method: 'POST', body},
      );
    } catch (error) {
      throw mapUploadError(error);
    }

    // Sin Authorization: la URL firmada ya es el permiso, y el bucket no conoce nuestro token.
    let uploaded: Response;
    try {
      uploaded = await this.fetchFn(ticket.upload.url, {
        method: ticket.upload.method,
        headers: ticket.upload.headers,
        body: file.blob,
      });
    } catch {
      throw new ServerEmojiError(
        'No se pudo subir la imagen. Revisá tu conexión e intentá de nuevo.',
      );
    }
    if (!uploaded.ok) {
      throw new ServerEmojiError(
        'No se pudo subir la imagen. Intentá de nuevo.',
      );
    }
    return toEmoji(ticket.emoji);
  }

  async deleteEmoji(serverId: string, emojiId: string): Promise<void> {
    try {
      await this.apiClient.request<void>(
        Endpoints.servers.emoji(serverId, emojiId),
        {
          method: 'DELETE',
        },
      );
    } catch (error) {
      throw mapCommonError(error);
    }
  }
}
