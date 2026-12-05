import {ApiError, Endpoints} from '@discordia/api-client';
import type {ApiClient} from '@discordia/api-client';
import type {
  ChannelResponse,
  OverrideChannelRolePermissionsRequest,
} from '@discordia/contracts';

import type {Channel} from '../model/ServerModel';
import type {
  ChannelRepository,
  ChannelRolePermissionsOverride,
  UpdateChannelInput,
} from '../model/ChannelRepository';

/** Mapea `ChannelResponse` de server-service al `Channel` de la app. */
function toChannel(response: ChannelResponse): Channel {
  return {
    id: response.channelId,
    name: response.name,
    kind: response.type === 'VOICE' ? 'voice' : 'text',
    index: response.position,
    ...(response.topic ? {topic: response.topic} : {}),
  };
}

/**
 * Repositorio HTTP para operaciones de canales contra server-service:
 * actualizar, eliminar y sobrescribir permisos de un rol en un canal.
 */
export class HttpChannelRepository implements ChannelRepository {
  constructor(private readonly client: ApiClient) {}

  async updateChannel(
    channelId: string,
    input: UpdateChannelInput,
  ): Promise<Channel> {
    const body = {
      ...(input.name !== undefined ? {name: input.name} : {}),
      ...(input.topic !== undefined ? {topic: input.topic} : {}),
    };
    try {
      const response = await this.client.request<ChannelResponse>(
        Endpoints.servers.updateChannel(channelId),
        {method: 'PATCH', body, auth: true},
      );
      return toChannel(response);
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new Error('No tienes permisos para editar este canal');
      }
      throw error;
    }
  }

  async deleteChannel(channelId: string): Promise<void> {
    try {
      await this.client.request<void>(
        Endpoints.servers.deleteChannel(channelId),
        {method: 'DELETE', auth: true},
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new Error('No tienes permisos para eliminar este canal');
      }
      throw error;
    }
  }

  /**
   * Estado vigente de los permisos de un rol en un canal: el backend devuelve
   * los permisos que el rol ya tiene en el servidor mientras no haya
   * sobrescritura en ese canal, que es con lo que arranca el editor.
   */
  async getChannelRolePermissions(
    channelId: string,
    roleId: number,
  ): Promise<ChannelRolePermissionsOverride> {
    return this.client.request<ChannelRolePermissionsOverride>(
      Endpoints.servers.overrideChannelRolePermissions(channelId, roleId),
      {method: 'GET', auth: true},
    );
  }

  /**
   * Sobrescribe los permisos de un rol en un canal específico, sin
   * tocar los permisos del rol en el resto del servidor.
   * @param channelId ID del canal
   * @param roleId ID del rol
   * @param permissions Códigos de permisos (vacío: deniega todos explícitamente)
   */
  async overrideChannelRolePermissions(
    channelId: string,
    roleId: number,
    permissions: string[],
  ): Promise<ChannelRolePermissionsOverride> {
    const body: OverrideChannelRolePermissionsRequest = {permissions};
    try {
      return await this.client.request<ChannelRolePermissionsOverride>(
        Endpoints.servers.overrideChannelRolePermissions(channelId, roleId),
        {method: 'PATCH', body, auth: true},
      );
    } catch (error) {
      if (error instanceof ApiError && error.status === 403) {
        throw new Error(
          'No tienes permisos para administrar roles en este servidor',
        );
      }
      throw error;
    }
  }
}
