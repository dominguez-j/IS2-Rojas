import type {Channel} from './ServerModel';

export type UpdateChannelInput = {
  name?: string;
  topic?: string;
};

export type ChannelRolePermissionsOverride = {
  channelId: string;
  roleId: number;
  permissions: string[];
};

/** Operaciones propias de la pantalla de ajustes de un canal. */
export interface ChannelRepository {
  updateChannel(channelId: string, input: UpdateChannelInput): Promise<Channel>;
  deleteChannel(channelId: string): Promise<void>;
  getChannelRolePermissions(
    channelId: string,
    roleId: number,
  ): Promise<ChannelRolePermissionsOverride>;
  overrideChannelRolePermissions(
    channelId: string,
    roleId: number,
    permissions: string[],
  ): Promise<ChannelRolePermissionsOverride>;
}
