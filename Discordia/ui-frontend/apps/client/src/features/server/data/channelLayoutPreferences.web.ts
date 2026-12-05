import type {ChannelLayoutPreferences} from '../model/ChannelLayout';

const STORAGE_KEY = 'discordia.channel-layout.v1';

function readPreferences(): Record<string, ChannelLayoutPreferences> {
  if (typeof globalThis.localStorage === 'undefined') return {};
  const serialized = globalThis.localStorage.getItem(STORAGE_KEY);
  if (!serialized) return {};

  const parsed: unknown = JSON.parse(serialized);
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    throw new Error(
      'Las preferencias locales de canales no tienen un formato válido.',
    );
  }

  for (const value of Object.values(parsed)) {
    if (
      !value ||
      typeof value !== 'object' ||
      !('categoryOrder' in value) ||
      !Array.isArray(value.categoryOrder) ||
      !value.categoryOrder.every((id: unknown) => typeof id === 'string') ||
      !('channelCategoryById' in value) ||
      !value.channelCategoryById ||
      typeof value.channelCategoryById !== 'object' ||
      Array.isArray(value.channelCategoryById) ||
      !Object.values(value.channelCategoryById).every(
        (categoryId: unknown) => typeof categoryId === 'string',
      ) ||
      ('channelOrderByCategory' in value &&
        (!value.channelOrderByCategory ||
          typeof value.channelOrderByCategory !== 'object' ||
          Array.isArray(value.channelOrderByCategory) ||
          !Object.values(value.channelOrderByCategory).every(
            (channelIds: unknown) =>
              Array.isArray(channelIds) &&
              channelIds.every(
                (channelId: unknown) => typeof channelId === 'string',
              ),
          )))
    ) {
      throw new Error(
        'Las preferencias locales de canales no tienen un formato válido.',
      );
    }
  }

  return parsed as Record<string, ChannelLayoutPreferences>;
}

export function getChannelLayoutPreferences(
  serverId: string,
): ChannelLayoutPreferences | null {
  return readPreferences()[serverId] ?? null;
}

export function saveChannelLayoutPreferences(
  serverId: string,
  preferences: ChannelLayoutPreferences,
): void {
  if (typeof globalThis.localStorage === 'undefined') return;
  const current = readPreferences();
  globalThis.localStorage.setItem(
    STORAGE_KEY,
    JSON.stringify({...current, [serverId]: preferences}),
  );
}
