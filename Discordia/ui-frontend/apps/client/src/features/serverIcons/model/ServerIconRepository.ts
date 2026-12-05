import type {ServerIconCrop} from '@discordia/contracts';

import type {
  ServerIcon,
  ServerIconImage,
  ServerIconUploadState,
} from './ServerIconModel';

export interface ServerIconRepository {
  /** Íconos vigentes de los servidores del usuario (solo los que tienen). */
  listIcons(): Promise<ServerIcon[]>;
  /** Ícono vigente con el original firmado, o `null` si el servidor no tiene. */
  getIcon(serverId: string): Promise<ServerIcon | null>;
  /** Pide la carga, sube el archivo y devuelve el `uploadId` que queda validándose. */
  uploadIcon(serverId: string, image: ServerIconImage): Promise<string>;
  getUploadState(
    serverId: string,
    uploadId: string,
  ): Promise<ServerIconUploadState>;
  updateCrop(
    serverId: string,
    uploadId: string,
    crop: ServerIconCrop,
  ): Promise<ServerIcon>;
  removeIcon(serverId: string): Promise<void>;
}
