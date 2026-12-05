import {
  createContext,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import {AppState, Platform} from 'react-native';

import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  type CompactProfile,
  type UserProfile,
} from '@discordia/contracts';
import {
  useUserProfileViewModel,
  type UserProfileRepository,
} from '@discordia/design-system';
import {getIdleTimeoutMs} from '@discordia/config';
import type {PublicProfileRepository} from '../../features/profile/model/PublicProfileRepository';
import type {
  CachedPublicProfile,
  CachedThumbnail,
} from '../cache/PublicProfileCacheStore';

import {useThumbnailInterest} from '../realtime/RealtimeProvider';

type ProfileResource<T> = {data: T | null; isLoading: boolean};

type ProfileContextValue = {
  compactProfile: ProfileResource<CompactProfile>;
  ownThumbnail: CachedThumbnail | null;
  ownUsername?: string;
  fullProfile: ProfileResource<UserProfile> & {error: string | null};
  publicProfiles: PublicProfileRepository | null;
  viewModel: ReturnType<typeof useUserProfileViewModel>;
};

const Context = createContext<ProfileContextValue | null>(null);

function compactFromFull(profile: UserProfile): CompactProfile {
  return {
    username: profile.username,
    alias: profile.alias,
    description: profile.description,
    state: profile.state,
    fallbackColor: profile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR,
    photo: profile.photo || null,
    avatarCrop: profile.avatarCrop ?? null,
  };
}

/** Única fuente React del perfil propio; el repository decide si el resumen sale de almacenamiento o red. */
export function ProfileProvider({
  repository,
  publicProfiles = null,
  children,
}: {
  repository: UserProfileRepository | null;
  publicProfiles?: PublicProfileRepository | null;
  children: ReactNode;
}) {
  const viewModel = useUserProfileViewModel(repository, {
    idleTimeoutMs: getIdleTimeoutMs(),
  });
  const {loadProfile} = viewModel;

  useEffect(() => {
    if (repository) void loadProfile();
  }, [loadProfile, repository]);

  useEffect(() => {
    if (!repository?.setAvatarTrackingActive) return;
    const setActive = (active: boolean) =>
      repository.setAvatarTrackingActive?.(active);
    if (Platform.OS === 'web' && typeof document !== 'undefined') {
      const onVisibility = () =>
        setActive(document.visibilityState !== 'hidden');
      onVisibility();
      document.addEventListener('visibilitychange', onVisibility);
      return () => {
        document.removeEventListener('visibilitychange', onVisibility);
        setActive(false);
      };
    }
    setActive(
      AppState.currentState !== 'background' &&
        AppState.currentState !== 'inactive',
    );
    const listener = AppState.addEventListener('change', state =>
      setActive(state === 'active'),
    );
    return () => {
      listener.remove();
      setActive(false);
    };
  }, [repository]);

  const ownUsername =
    viewModel.userProfile?.username ?? viewModel.compactProfile?.username;
  const confirmedThumbnail = useThumbnailProjection(
    publicProfiles,
    ownUsername,
  );
  const value = useMemo<ProfileContextValue>(() => {
    const presentation = viewModel.avatarPresentation;
    const thumbnail =
      presentation &&
      (presentation.pending ||
        confirmedThumbnail?.avatarUploadId !== presentation.uploadId ||
        !confirmedThumbnail?.thumbnailUri)
        ? {
            avatarUploadId: presentation.uploadId,
            thumbnailUri: presentation.uri,
            avatarCrop: presentation.crop,
            fallbackColor:
              viewModel.userProfile?.fallbackColor ??
              viewModel.compactProfile?.fallbackColor ??
              DEFAULT_AVATAR_FALLBACK_COLOR,
          }
        : confirmedThumbnail;
    const full = viewModel.userProfile;
    const base = full ? compactFromFull(full) : viewModel.compactProfile;
    const compact =
      base && thumbnail
        ? {
            ...base,
            photo: thumbnail.thumbnailUri,
            avatarCrop: thumbnail.avatarCrop,
            fallbackColor: thumbnail.fallbackColor,
          }
        : base;
    const hasPendingLoad =
      Boolean(repository) &&
      viewModel.profileRevision === 0 &&
      !viewModel.error;
    return {
      compactProfile: {
        data: compact,
        isLoading: !compact && (viewModel.loading || hasPendingLoad),
      },
      fullProfile: {
        data: full,
        isLoading: viewModel.loading || (!full && hasPendingLoad),
        error: viewModel.error,
      },
      viewModel,
      publicProfiles,
      ownThumbnail: thumbnail ?? null,
      ownUsername,
    };
  }, [repository, viewModel, publicProfiles, confirmedThumbnail, ownUsername]);

  return <Context.Provider value={value}>{children}</Context.Provider>;
}

export function useProfile(): ProfileContextValue {
  const value = useContext(Context);
  if (!value) throw new Error('useProfile requiere ProfileProvider');
  return value;
}

/** Perfil propio local disponible sin esperar la consulta del perfil completo. */
export function useCachedOwnProfile(): CompactProfile | null {
  return useContext(Context)?.compactProfile.data ?? null;
}

function useThumbnailProjection(
  repository: PublicProfileRepository | null,
  username?: string | null,
): CachedThumbnail | null {
  const source = username
    ? repository?.summaryFor(username)?.thumbnail
    : undefined;
  const [observed, setObserved] = useState<{
    source: typeof source;
    thumbnail: CachedThumbnail | null;
  } | null>(null);

  useEffect(
    () => source?.subscribe(thumbnail => setObserved({source, thumbnail})),
    [source],
  );
  return observed?.source === source
    ? (observed?.thumbnail ?? null)
    : (source?.peek() ?? null);
}

export function usePublicThumbnail(
  username?: string | null,
): CachedThumbnail | null {
  const profile = useContext(Context);
  useThumbnailInterest([username]);
  const thumbnail = useThumbnailProjection(
    profile?.publicProfiles ?? null,
    username,
  );
  return profile?.ownUsername &&
    username?.toLowerCase() === profile.ownUsername.toLowerCase()
    ? profile.ownThumbnail
    : thumbnail;
}

export function useOwnThumbnail(): CachedThumbnail | null {
  return useContext(Context)?.ownThumbnail ?? null;
}

/** Ausente en superficies aisladas que reciben un perfil ya resuelto. */
export function usePublicProfiles(): PublicProfileRepository | null {
  return useContext(Context)?.publicProfiles ?? null;
}

/**
 * Resumen reactivo de un perfil público: publica la caché y luego la consulta
 * liviana confirmada por el backend. No pide el avatar completo.
 */
export function usePublicProfileSummary(
  username?: string | null,
): CachedPublicProfile | null {
  const profile = useContext(Context);
  const repository = profile?.publicProfiles;
  const normalized = username?.toLowerCase() ?? '';
  useThumbnailInterest([normalized]);

  useEffect(() => {
    if (!repository || !normalized) return;
    void repository.refreshSummary(normalized).catch(() => undefined);
  }, [repository, normalized]);

  if (!repository || !normalized) return null;
  return ownSummary(
    repository.summaryFor(normalized).store.value.value,
    normalized,
    profile,
  );
}

/**
 * Resúmenes de varias filas (miembros, DMs, amigos) con concurrencia acotada.
 * Las claves se normalizan para no refrescar dos veces al mismo usuario.
 */
export function usePublicProfileSummaries(
  usernames: (string | null | undefined)[],
  refresh = true,
): Record<string, CachedPublicProfile> {
  const profile = useContext(Context);
  const repository = profile?.publicProfiles;
  const key = [
    ...new Set(
      usernames
        .filter((username): username is string => Boolean(username))
        .map(username => username.toLowerCase()),
    ),
  ]
    .sort()
    .join('|');
  useThumbnailInterest(key ? key.split('|') : []);

  useEffect(() => {
    if (!repository || !key || !refresh) return;
    void repository.refreshSummaries(key.split('|')).catch(() => undefined);
  }, [repository, key, refresh]);

  const summaries: Record<string, CachedPublicProfile> = {};
  if (repository && key) {
    for (const username of key.split('|')) {
      const summary = ownSummary(
        repository.summaryFor(username).store.value.value,
        username,
        profile,
      );
      if (summary) summaries[username] = summary;
    }
  }
  return summaries;
}

/** No oculta valores anteriores durante una recarga; error solo sin perfil disponible. */
export function usePublicProfileStatuses(
  usernames: (string | undefined)[],
): Record<string, 'loading' | 'ready' | 'error'> {
  const repository = usePublicProfiles();
  const statuses: Record<string, 'loading' | 'ready' | 'error'> = {};
  if (repository)
    for (const value of usernames) {
      if (!value) continue;
      const username = value.toLowerCase();
      const store = repository.summaryFor(username).store;
      statuses[username] = store.value.value
        ? 'ready'
        : store.error.value
          ? 'error'
          : 'loading';
    }
  return statuses;
}

function ownSummary(
  summary: CachedPublicProfile | null,
  username: string,
  profile: ProfileContextValue | null,
): CachedPublicProfile | null {
  if (!profile?.ownThumbnail || profile.ownUsername?.toLowerCase() !== username)
    return summary;
  if (summary) return {...summary, ...profile.ownThumbnail};
  const own = profile.fullProfile.data;
  if (!own) return null;
  return {
    username,
    profileId: own.profileId,
    alias: own.alias,
    description: own.description,
    state: own.state,
    statusText: own.statusText,
    createdAt: own.createdAt,
    ...profile.ownThumbnail,
  };
}
