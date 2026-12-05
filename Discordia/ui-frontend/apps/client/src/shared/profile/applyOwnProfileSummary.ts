import type {CompactProfile} from '@discordia/contracts';
import type {PublicUserSummary} from '../../features/server/model/ServerModel';

/** La fila propia usa su caché de sesión y conserva identidad, roles y fechas. */
export function applyOwnProfileSummary<T extends PublicUserSummary>(
  user: T,
  profile: CompactProfile | null,
): T {
  if (
    !profile ||
    user.username?.toLowerCase() !== profile.username.toLowerCase()
  )
    return user;
  const name = profile.alias || profile.username;
  return {
    ...user,
    profileStatus: 'ready',
    name,
    initials: name.trim().slice(0, 1).toUpperCase(),
    color: profile.fallbackColor,
    photo: profile.photo,
    avatarCrop: profile.avatarCrop ?? null,
    description: profile.description,
    state: profile.state,
  };
}
