import type {PublicUserSummary} from '../../features/server/model/ServerModel';
import type {CachedPublicProfile} from '../cache/PublicProfileCacheStore';

/** Actualiza datos visibles sin cambiar la identidad de selección, roles ni conversación. */
export function applyPublicProfileSummary<T extends PublicUserSummary>(
  user: T,
  summary: CachedPublicProfile | null | undefined,
): T {
  if (!summary) return user;
  const name = summary.alias || user.username || user.name;
  return {
    ...user,
    profileStatus: 'ready',
    name,
    initials: name.trim().slice(0, 1).toUpperCase(),
    color: summary.fallbackColor,
    state: summary.state,
    photo: summary.thumbnailUri,
    avatarCrop: summary.avatarCrop,
    description: summary.description,
    createdAt: summary.createdAt,
    statusText: summary.statusText,
  };
}
