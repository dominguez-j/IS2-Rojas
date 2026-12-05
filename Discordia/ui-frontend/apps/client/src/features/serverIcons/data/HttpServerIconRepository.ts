import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import {
  SERVER_ICON_CROP_TYPE,
  SERVER_ICON_IMAGE_FORMAT_TYPE,
  SERVER_ICON_IMAGE_TOO_LARGE_TYPE,
  describeHttpStatus,
  isProblemType,
} from '@discordia/contracts';
import type {
  RequestServerIconUploadRequest,
  ServerIconCrop,
  ServerIconResponse,
  ServerIconsResponse,
  ServerIconUploadResponse,
  ServerIconUploadStatusResponse,
  UpdateServerIconRequest,
} from '@discordia/contracts';

import {ServerIconError} from '../model/ServerIconModel';
import type {
  ServerIcon,
  ServerIconImage,
  ServerIconUploadState,
} from '../model/ServerIconModel';
import type {ServerIconRepository} from '../model/ServerIconRepository';

function toIcon(response: ServerIconResponse): ServerIcon {
  return {
    serverId: response.serverId,
    uploadId: response.uploadId,
    imageUrl: response.imageUrl,
    thumbnailUrl: response.thumbnailUrl,
    crop: response.crop,
    expiresAt: Date.parse(response.urlsExpireAt),
  };
}

function mapError(error: unknown): unknown {
  if (!(error instanceof ApiError)) return error;
  if (isProblemType(error.body, SERVER_ICON_IMAGE_FORMAT_TYPE)) {
    return new ServerIconError(
      'El ícono tiene que ser una imagen PNG, JPG o WEBP.',
    );
  }
  if (isProblemType(error.body, SERVER_ICON_IMAGE_TOO_LARGE_TYPE)) {
    return new ServerIconError('La imagen no puede superar los 5 MB.');
  }
  if (isProblemType(error.body, SERVER_ICON_CROP_TYPE)) {
    return new ServerIconError('El recorte de la imagen no es válido.');
  }
  if (error.status === 403) {
    return new ServerIconError(
      'Solo el propietario puede cambiar el ícono del servidor.',
    );
  }
  if (error.status === 404) {
    return new ServerIconError(
      'El ícono cambió mientras lo editabas. Volvé a abrir los ajustes.',
    );
  }
  if (error.status === 503) {
    return new ServerIconError(
      'No se pueden guardar imágenes en este momento. Probá más tarde.',
    );
  }
  return new ServerIconError(describeHttpStatus(error.status));
}

async function mapped<T>(request: Promise<T>): Promise<T> {
  try {
    return await request;
  } catch (error) {
    throw mapError(error);
  }
}

/**
 * Ícono del servidor. La carga va en dos pasos, como la foto de perfil y los emojis:
 * server-service reserva un intento y firma la subida, y el archivo va con `PUT` directo al
 * bucket, sin pasar por el gateway. El ícono vigente cambia recién cuando el servicio de
 * imágenes aprueba el archivo.
 */
export class HttpServerIconRepository implements ServerIconRepository {
  constructor(
    private readonly apiClient: ApiClient,
    private readonly fetchFn: typeof fetch = (input, init) =>
      fetch(input, init),
  ) {}

  async listIcons(): Promise<ServerIcon[]> {
    const response = await this.apiClient.request<ServerIconsResponse>(
      Endpoints.servers.icons,
    );
    return response.icons.map(toIcon);
  }

  async getIcon(serverId: string): Promise<ServerIcon | null> {
    const response = await mapped(
      this.apiClient.request<ServerIconResponse | undefined>(
        Endpoints.servers.icon(serverId),
      ),
    );
    return response ? toIcon(response) : null;
  }

  async uploadIcon(serverId: string, image: ServerIconImage): Promise<string> {
    const body: RequestServerIconUploadRequest = {
      contentType: image.mimeType,
      sizeBytes: image.blob.size,
      crop: image.crop,
    };
    const ticket = await mapped(
      this.apiClient.request<ServerIconUploadResponse>(
        Endpoints.servers.iconUploads(serverId),
        {
          method: 'POST',
          body,
        },
      ),
    );

    // Sin Authorization: la URL firmada ya es el permiso, y el bucket no conoce nuestro token.
    let uploaded: Response;
    try {
      uploaded = await this.fetchFn(ticket.upload.url, {
        method: ticket.upload.method,
        headers: ticket.upload.headers,
        body: image.blob,
      });
    } catch {
      throw new ServerIconError(
        'No se pudo subir la imagen. Revisá tu conexión e intentá de nuevo.',
      );
    }
    if (!uploaded.ok) {
      throw new ServerIconError(
        uploaded.status === 403
          ? 'La autorización para subir la imagen venció. Volvé a intentarlo.'
          : 'No se pudo subir la imagen. Intentá de nuevo.',
      );
    }
    return ticket.uploadId;
  }

  async getUploadState(
    serverId: string,
    uploadId: string,
  ): Promise<ServerIconUploadState> {
    const response = await mapped(
      this.apiClient.request<ServerIconUploadStatusResponse>(
        Endpoints.servers.iconUpload(serverId, uploadId),
      ),
    );
    return {
      status: response.status,
      current: response.current,
      rejectionReason: response.rejectionReason,
    };
  }

  async updateCrop(
    serverId: string,
    uploadId: string,
    crop: ServerIconCrop,
  ): Promise<ServerIcon> {
    const body: UpdateServerIconRequest = {uploadId, crop};
    const response = await mapped(
      this.apiClient.request<ServerIconResponse>(
        Endpoints.servers.icon(serverId),
        {
          method: 'PATCH',
          body,
        },
      ),
    );
    return toIcon(response);
  }

  async removeIcon(serverId: string): Promise<void> {
    await mapped(
      this.apiClient.request<void>(Endpoints.servers.icon(serverId), {
        method: 'DELETE',
      }),
    );
  }
}
