import {useEffect, useState} from 'react';
import type {UserProfile} from '@discordia/contracts';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import type {ServerMember} from '../../server/model/ServerModel';
import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import {
  usePublicProfiles,
  usePublicThumbnail,
} from '../../../shared/profile/ProfileProvider';

/**
 * La tarjeta se monta por apertura y username: nunca presenta la respuesta de otro usuario.
 * Mientras llega el perfil completo muestra el resumen cacheado (catálogo de la sesión o
 * copia local), así la apertura no espera a la red.
 */
export function usePublicProfile(selected: ServerMember | null) {
  const repository = usePublicProfiles();
  const username = selected?.username ?? selected?.id ?? '';
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{
    repository: typeof repository;
    profile?: UserProfile;
    failed?: boolean;
  } | null>(null);
  const [stored, setStored] = useState<{
    repository: typeof repository;
    summary: CachedPublicProfile | null;
  } | null>(null);
  useEffect(() => {
    if (!repository || !username) return;
    let cancelled = false;
    repository
      .getCachedProfile(username)
      .then(summary => {
        if (!cancelled) setStored({repository, summary});
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, [repository, username]);
  useEffect(() => {
    if (!repository || !username) return;
    let cancelled = false;
    repository
      .getProfile(username)
      .then(profile => {
        if (!cancelled) setResult({repository, profile});
      })
      .catch(() => {
        if (!cancelled) setResult({repository, failed: true});
      });
    return () => {
      cancelled = true;
    };
  }, [repository, username, attempt]);
  const current = result?.repository === repository ? result : null;
  const profile = current?.profile;
  const thumbnail = usePublicThumbnail(username);
  const cachedSummary =
    (repository && username
      ? repository.summaryFor(username).store.value.value
      : null) ?? (stored?.repository === repository ? stored.summary : null);
  const cachedMember =
    selected && cachedSummary
      ? applyPublicProfileSummary(selected, {
          ...cachedSummary,
          ...(thumbnail ?? {}),
        })
      : selected;
  const member: ServerMember | null = !repository
    ? selected
    : profile && selected
      ? {
          ...selected,
          id: profile.profileId,
          username: profile.username,
          name: profile.alias || profile.username,
          initials: (profile.alias || profile.username)
            .trim()
            .slice(0, 1)
            .toUpperCase(),
          color:
            thumbnail?.fallbackColor ?? profile.fallbackColor ?? selected.color,
          photo: thumbnail ? thumbnail.thumbnailUri : profile.photo || null,
          avatarCrop: thumbnail ? thumbnail.avatarCrop : profile.avatarCrop,
          state: profile.state,
          description: profile.description,
          createdAt: profile.createdAt,
          statusText: profile.statusText,
        }
      : cachedMember;
  return {
    member,
    loading: Boolean(repository) && !current,
    error: current?.failed ? 'No se pudo cargar el perfil público.' : null,
    retry: () => {
      setResult(null);
      setAttempt(value => value + 1);
    },
  };
}
