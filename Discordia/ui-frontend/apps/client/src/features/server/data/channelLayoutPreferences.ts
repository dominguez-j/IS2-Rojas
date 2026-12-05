import type {ChannelLayoutPreferences} from '../model/ChannelLayout';

const preferencesByServer = new Map<string, ChannelLayoutPreferences>();

export function getChannelLayoutPreferences(
  serverId: string,
): ChannelLayoutPreferences | null {
  return preferencesByServer.get(serverId) ?? null;
}

export function saveChannelLayoutPreferences(
  serverId: string,
  preferences: ChannelLayoutPreferences,
): void {
  preferencesByServer.set(serverId, preferences);
}
