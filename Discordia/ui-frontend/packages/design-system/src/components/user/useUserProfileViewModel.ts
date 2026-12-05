import {useState, useCallback, useEffect, useLayoutEffect, useRef} from 'react';

import {
  DEFAULT_AVATAR_FALLBACK_COLOR,
  mapStateToUserProfileState,
  type AvatarCrop,
} from '@discordia/contracts';

import type {
  EditableUserProfile,
  CompactProfile,
  SaveUserProfileInput,
  UserProfileRepository,
} from './types';
import {
  USER_IDLE_TIMEOUT_MS,
  normalizeUserAlias,
  normalizeUserDescription,
  normalizeUserStatusText,
  isValidUserAlias,
} from './types';
import {
  isSupportedAvatarDimensions,
  type PickAvatarImageResult,
  type PickedAvatarImage,
} from './AvatarImagePicker';
import {pickAvatarImage} from './pickAvatarImage';

const profileRequests = new WeakMap<
  UserProfileRepository,
  Promise<EditableUserProfile>
>();

function loadProfileOnce(
  repository: UserProfileRepository,
): Promise<EditableUserProfile> {
  const existingRequest = profileRequests.get(repository);
  if (existingRequest) return existingRequest;

  const request = Promise.resolve().then(() => repository.getUserProfile());
  profileRequests.set(repository, request);
  const clearRequest = () => {
    if (profileRequests.get(repository) === request) {
      profileRequests.delete(repository);
    }
  };
  void request.then(clearRequest, clearRequest);
  return request;
}

export type UserProfileViewModelOptions = {
  /** Inactividad tras la cual el estado pasa a "Ausente" automáticamente. */
  idleTimeoutMs?: number;
};

export function useUserProfileViewModel(
  repository: UserProfileRepository | null,
  {idleTimeoutMs = USER_IDLE_TIMEOUT_MS}: UserProfileViewModelOptions = {},
) {
  const [userProfile, setUserProfile] = useState<EditableUserProfile | null>(
    null,
  );
  const [compactProfile, setCompactProfile] = useState<CompactProfile | null>(
    null,
  );
  const [profileRevision, setProfileRevision] = useState(0);
  const [loading, setLoading] = useState(false);
  const [saving, setSaving] = useState(false);
  const saveInFlight = useRef(false);
  const [error, setError] = useState<string | null>(null);
  const [avatarUri, setAvatarUri] = useState<string | null>(null);
  const [savedAvatarUri, setSavedAvatarUri] = useState<string | null>(null);
  const [savedStatusText, setSavedStatusText] = useState('');
  const [selectedAvatar, setSelectedAvatar] =
    useState<PickedAvatarImage | null>(null);
  const [editedAvatarCrop, setEditedAvatarCrop] = useState<AvatarCrop | null>(
    null,
  );
  const [avatarRemovalPending, setAvatarRemovalPending] = useState(false);
  const [lastActivityAt, setLastActivityAt] = useState(0);
  const inactivityUpdateInFlight = useRef(false);
  const latestProfile = useRef<EditableUserProfile | null>(null);
  const lastActivityRecordedAt = useRef<number | null>(null);
  const repositoryRef = useRef(repository);
  const profileRequestId = useRef(0);
  const actionRevision = useRef(0);
  const avatarPickId = useRef(0);
  const lastRemoteProfile = useRef<EditableUserProfile | null>(null);

  // El transform de signals convierte estas lecturas en una suscripción del
  // hook: cuando el repository publica la caché o el perfil remoto, el
  // componente que usa el viewmodel se vuelve a renderizar.
  const avatarPresentation = repository?.avatarPresentation?.value ?? null;
  const profileStore = repository?.profileStore ?? null;
  const snapshot = profileStore ? profileStore.value.value : null;
  const storeRemoteProfile =
    snapshot?.source === 'remote' ? snapshot.profile : null;
  const storeCompactProfile =
    snapshot?.source === 'cache' ? snapshot.profile : null;
  const storeLoading = profileStore ? profileStore.isLoading.value : false;
  const storeError = profileStore ? profileStore.error.value : null;

  useEffect(
    () => () => {
      actionRevision.current += 1;
      avatarPickId.current += 1;
    },
    [],
  );
  useEffect(() => {
    const uri = selectedAvatar?.uri;
    return () => {
      if (
        uri?.startsWith('blob:') &&
        typeof URL !== 'undefined' &&
        typeof URL.revokeObjectURL === 'function'
      ) {
        URL.revokeObjectURL(uri);
      }
    };
  }, [selectedAvatar?.uri]);
  useLayoutEffect(() => {
    if (repositoryRef.current !== repository) {
      repositoryRef.current = repository;
      profileRequestId.current += 1;
      actionRevision.current += 1;
      avatarPickId.current += 1;
      lastRemoteProfile.current = null;
      setSelectedAvatar(null);
      setProfileRevision(0);
      setLoading(false);
      setError(null);
      setUserProfile(null);
      setCompactProfile(null);
      setAvatarUri(null);
      setSavedAvatarUri(null);
      setAvatarRemovalPending(false);
      setEditedAvatarCrop(null);
    }
  }, [repository]);

  useLayoutEffect(() => {
    if (!storeRemoteProfile || lastRemoteProfile.current === storeRemoteProfile)
      return;
    lastRemoteProfile.current = storeRemoteProfile;
    setUserProfile(storeRemoteProfile);
    setCompactProfile(null);
    setAvatarUri(storeRemoteProfile.photo || null);
    setSavedAvatarUri(storeRemoteProfile.photo || null);
    setAvatarRemovalPending(false);
    setEditedAvatarCrop(null);
    // Último valor persistido: sirve para detectar cambios y para poder
    // revertir el texto de estado sin pisar el que trajo el GET.
    setSavedStatusText(storeRemoteProfile.statusText);
    setProfileRevision(revision => revision + 1);
  }, [storeRemoteProfile]);

  useEffect(() => {
    latestProfile.current = userProfile;
  }, [userProfile]);

  /**
   * El ausente automático usa el mismo PATCH que el cambio manual, marcado como `INACTIVITY`:
   * así lo ven los demás y user-service puede distinguirlo de uno elegido a mano. User-service
   * nunca pisa una elección manual (aunque venga de otro dispositivo) y devuelve el estado
   * vigente, que es el que se muestra. Si falla, se vuelve a intentar con la próxima actividad.
   */
  const applyInactivityState = useCallback(
    async (state: 'IDLE' | 'ONLINE') => {
      if (
        !repository ||
        saveInFlight.current ||
        inactivityUpdateInFlight.current
      ) {
        return;
      }
      inactivityUpdateInFlight.current = true;
      try {
        const updated = await repository.updateUserProfile({
          state,
          stateSource: 'INACTIVITY',
        });
        if (repositoryRef.current !== repository) return;
        setUserProfile(current =>
          current
            ? {
                ...current,
                state: updated.state,
                stateSource: updated.stateSource,
              }
            : current,
        );
      } catch {
        // Sin red el estado queda como estaba; la próxima actividad o inactividad reintenta.
      } finally {
        inactivityUpdateInFlight.current = false;
      }
    },
    [repository],
  );

  useEffect(() => {
    // Solo "en línea" pasa a ausente por inactividad: los demás states (idle,
    // do-not-disturb, hidden) son una elección del usuario.
    if (userProfile?.state !== 'online') {
      return;
    }

    const timer = setTimeout(() => {
      void applyInactivityState('IDLE');
    }, idleTimeoutMs);

    return () => clearTimeout(timer);
  }, [lastActivityAt, userProfile?.state, idleTimeoutMs, applyInactivityState]);

  const recordActivity = useCallback(() => {
    const current = latestProfile.current;
    if (current?.state === 'idle' && current.stateSource === 'INACTIVITY') {
      void applyInactivityState('ONLINE');
    }
    const now = Date.now();
    if (
      lastActivityRecordedAt.current !== null &&
      now - lastActivityRecordedAt.current < 1000
    ) {
      return;
    }

    lastActivityRecordedAt.current = now;
    setLastActivityAt(now);
  }, [applyInactivityState]);

  const loadProfile = useCallback(async () => {
    if (!repository) {
      setLoading(false);
      setError('No se pudo determinar el username para cargar el perfil.');
      return;
    }
    if (repository.refreshProfile && repository.profileStore) {
      setError(null);
      const outcome = await repository.refreshProfile();
      if (outcome.status === 'error') {
        setError('No se pudo cargar el perfil.');
      }
      return;
    }
    const requestId = ++profileRequestId.current;
    setLoading(true);
    setError(null);
    try {
      if (repository.getCompactProfile) {
        try {
          const compact = await repository.getCompactProfile();
          if (
            repositoryRef.current === repository &&
            profileRequestId.current === requestId
          ) {
            setCompactProfile(compact);
          }
        } catch {
          // Una caché dañada no debe impedir consultar el perfil real.
        }
      }
      const profile = await loadProfileOnce(repository);
      if (
        repositoryRef.current !== repository ||
        profileRequestId.current !== requestId
      ) {
        return;
      }
      setUserProfile(profile);
      setCompactProfile(null);
      setAvatarUri(profile.photo || null);
      setSavedAvatarUri(profile.photo || null);
      setAvatarRemovalPending(false);
      setEditedAvatarCrop(null);
      // Último valor persistido: sirve para detectar cambios y para poder
      // revertir el texto de estado sin pisar el que trajo el GET.
      setSavedStatusText(profile.statusText);
      setProfileRevision(revision => revision + 1);
    } catch {
      if (
        repositoryRef.current === repository &&
        profileRequestId.current === requestId
      ) {
        setError('No se pudo cargar el perfil.');
      }
    } finally {
      if (
        repositoryRef.current === repository &&
        profileRequestId.current === requestId
      ) {
        setLoading(false);
      }
    }
  }, [repository]);

  const pickAvatar = useCallback(async (): Promise<PickAvatarImageResult> => {
    const revision = actionRevision.current;
    const request = ++avatarPickId.current;
    try {
      const validate = repository?.validateAvatarSelection?.bind(repository);
      const result = await pickAvatarImage(validate);
      const superseded =
        repositoryRef.current !== repository ||
        revision !== actionRevision.current ||
        request !== avatarPickId.current;
      const dimensionsTooLarge =
        result.ok &&
        (result.image.width !== undefined ||
          result.image.height !== undefined) &&
        !isSupportedAvatarDimensions(
          result.image.width ?? 0,
          result.image.height ?? 0,
        );
      if (superseded || dimensionsTooLarge) {
        if (
          result.ok &&
          result.image.uri?.startsWith('blob:') &&
          typeof URL !== 'undefined' &&
          typeof URL.revokeObjectURL === 'function'
        )
          URL.revokeObjectURL(result.image.uri);
        return {
          ok: false,
          reason: superseded ? 'canceled' : 'dimensions-too-large',
        };
      }
      if (result.ok) {
        const image = result.image;
        const crop =
          image.crop ??
          (image.width && image.height
            ? {
                width: image.width,
                height: image.height,
                centerX: 5000,
                centerY: 5000,
                radius: 10000,
              }
            : undefined);
        setSelectedAvatar({...image, crop});
        if (result.image.uri) setAvatarUri(result.image.uri);
        setAvatarRemovalPending(false);
        setEditedAvatarCrop(null);
      }
      return result;
    } catch {
      return {ok: false, reason: 'unsupported-format'};
    }
  }, [repository]);

  const setAvatarCrop = useCallback(
    (crop: AvatarCrop) => {
      if (selectedAvatar)
        setSelectedAvatar(image => (image ? {...image, crop} : image));
      else setEditedAvatarCrop(crop);
    },
    [selectedAvatar],
  );

  const loadOriginalAvatar = useCallback(
    async (uploadId: string, isCurrent: () => boolean) => {
      const revision = actionRevision.current;
      const avatar = await repository?.getAvatar?.();
      if (
        !isCurrent() ||
        repositoryRef.current !== repository ||
        revision !== actionRevision.current ||
        avatar?.uploadId !== uploadId ||
        !avatar.url
      )
        return null;

      setUserProfile(current =>
        current
          ? {
              ...current,
              photo: avatar.url ?? '',
              avatarUploadId: uploadId,
              avatarCrop: avatar.crop ?? null,
            }
          : current,
      );
      setAvatarUri(avatar.url);
      setSavedAvatarUri(avatar.url);
      return {uri: avatar.url, crop: avatar.crop ?? null};
    },
    [repository],
  );

  const saveProfile = useCallback(
    async (
      input: SaveUserProfileInput,
      onSaveError?: (message: string) => void,
    ): Promise<boolean> => {
      if (saveInFlight.current) return false;
      if (!repository) {
        setError('No se pudo determinar el username para guardar el perfil.');
        return false;
      }
      if (
        input.alias.includes('\0') ||
        input.description.includes('\0') ||
        (userProfile?.statusText ?? '').includes('\0')
      ) {
        setError(
          'El perfil contiene caracteres no admitidos. Revisá los campos e intentá nuevamente.',
        );
        return false;
      }
      if (
        !isValidUserAlias(input.alias) ||
        (input.fallbackColor && !/^#[0-9a-fA-F]{6}$/.test(input.fallbackColor))
      ) {
        setError('Revisá el alias y el color del avatar antes de guardar.');
        return false;
      }
      const revision = actionRevision.current;
      const currentAvatarId = avatarPresentation
        ? avatarPresentation.pending
          ? null
          : avatarPresentation.uploadId
        : userProfile?.avatarUploadId;

      setError(null);
      saveInFlight.current = true;
      setSaving(true);
      try {
        let resource: 'perfil' | 'avatar' = 'perfil';
        let updated;
        try {
          updated = await repository.updateUserProfile({
            alias: normalizeUserAlias(input.alias),
            description: normalizeUserDescription(input.description),
            // El texto de estado se edita aparte (CustomStatus) pero viaja en el
            // mismo PATCH que alias/descripción.
            statusText: normalizeUserStatusText(userProfile?.statusText ?? ''),
            // Solo viaja si cambió: reenviar el mismo estado lo volvería manual y un ausente
            // automático dejaría de revertirse solo al volver la actividad.
            ...(userProfile?.state !== input.state
              ? {state: mapStateToUserProfileState(input.state)}
              : {}),
            ...(!selectedAvatar && editedAvatarCrop && currentAvatarId
              ? {
                  avatarCrop: {
                    ...editedAvatarCrop,
                    uploadId: currentAvatarId,
                  },
                }
              : {}),
          });
          resource = 'avatar';
          if (
            input.fallbackColor &&
            input.fallbackColor !==
              (userProfile?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR)
          ) {
            if (!repository.updateAvatarColor)
              throw new Error('No se pudo cambiar el color del avatar.');
            await repository.updateAvatarColor(input.fallbackColor);
          }
          if (selectedAvatar) {
            if (!repository.uploadAvatar)
              throw new Error('No se pudo subir la imagen.');
            await repository.uploadAvatar(selectedAvatar);
          } else if (avatarRemovalPending) {
            if (!repository.deleteAvatar)
              throw new Error('No se pudo eliminar la imagen.');
            await repository.deleteAvatar();
          }
        } catch (cause) {
          if (repositoryRef.current === repository) {
            const message =
              cause instanceof Error &&
              cause.message.startsWith('La autorización')
                ? cause.message
                : `No se pudo actualizar el ${resource}. Intentá nuevamente.`;
            if (onSaveError) onSaveError(message);
            else if (revision === actionRevision.current) setError(message);
          }
          return false;
        }

        if (repositoryRef.current !== repository) return false;

        const visibleAvatarUri = selectedAvatar ? savedAvatarUri : avatarUri;
        setUserProfile(() => ({
          ...updated,
          state: input.state,
          photo: visibleAvatarUri ?? '',
          fallbackColor: input.fallbackColor ?? userProfile?.fallbackColor,
          avatarUploadId: avatarRemovalPending
            ? null
            : userProfile?.avatarUploadId,
          avatarCrop: avatarRemovalPending
            ? null
            : (editedAvatarCrop ?? userProfile?.avatarCrop),
        }));
        setAvatarUri(current =>
          current === avatarUri ? visibleAvatarUri : current,
        );
        setSelectedAvatar(current =>
          current === selectedAvatar ? null : current,
        );
        setEditedAvatarCrop(current =>
          current === editedAvatarCrop ? null : current,
        );
        setAvatarRemovalPending(current =>
          current === avatarRemovalPending ? false : current,
        );
        setSavedAvatarUri(visibleAvatarUri);
        setSavedStatusText(updated.statusText);
        return true;
      } finally {
        saveInFlight.current = false;
        setSaving(false);
      }
    },
    [
      avatarRemovalPending,
      avatarPresentation,
      avatarUri,
      editedAvatarCrop,
      repository,
      savedAvatarUri,
      selectedAvatar,
      userProfile,
    ],
  );

  const saveStatusText = useCallback((statusText: string) => {
    setUserProfile(prev =>
      prev ? {...prev, statusText: normalizeUserStatusText(statusText)} : prev,
    );
  }, []);

  const clearError = useCallback(() => {
    setError(null);
    repository?.clearProfileError?.();
  }, [repository]);

  const revertAvatar = useCallback(() => {
    avatarPickId.current += 1;
    setAvatarUri(savedAvatarUri);
    setSelectedAvatar(null);
    setEditedAvatarCrop(null);
    setAvatarRemovalPending(false);
    setUserProfile(current =>
      current ? {...current, photo: savedAvatarUri ?? ''} : current,
    );
  }, [savedAvatarUri]);

  const revertStatusText = useCallback(() => {
    setUserProfile(prev =>
      prev ? {...prev, statusText: savedStatusText} : prev,
    );
  }, [savedStatusText]);

  const removeAvatar = useCallback(async (): Promise<void> => {
    if (!repository?.deleteAvatar) {
      setError('No se pudo eliminar la imagen.');
      return;
    }
    setSelectedAvatar(null);
    setEditedAvatarCrop(null);
    setAvatarRemovalPending(Boolean(avatarPresentation?.uri ?? savedAvatarUri));
    setAvatarUri(null);
    setUserProfile(current => (current ? {...current, photo: ''} : current));
  }, [repository, savedAvatarUri, avatarPresentation]);

  const cancelPendingActions = useCallback(() => {
    actionRevision.current += 1;
    setSelectedAvatar(null);
    setEditedAvatarCrop(null);
    setError(null);
  }, []);

  const authoritativeProfile = userProfile ?? storeRemoteProfile;
  const displayedProfile =
    authoritativeProfile && avatarPresentation
      ? {
          ...authoritativeProfile,
          photo: avatarPresentation.uri ?? '',
          avatarCrop: avatarPresentation.crop,
          avatarUploadId: avatarPresentation.pending
            ? authoritativeProfile.avatarUploadId
            : avatarPresentation.uploadId,
        }
      : authoritativeProfile;

  return {
    // El remoto del store se muestra ya en el render en que llega, antes de
    // que el efecto lo copie al estado editable. Si no, entre la caché y el
    // perfil completo hay un render sin ninguno de los dos y el avatar cae al
    // color de fallback.
    userProfile: displayedProfile,
    avatarPresentation,
    compactProfile: storeCompactProfile ?? compactProfile,
    profileRevision,
    loading: loading || storeLoading,
    error: error ?? (storeError ? 'No se pudo cargar el perfil.' : null),
    clearError,
    loadProfile,
    pickAvatar,
    avatarUri:
      avatarPresentation && !selectedAvatar && !avatarRemovalPending
        ? avatarPresentation.uri
        : avatarUri,
    savedAvatarUri: avatarPresentation
      ? avatarPresentation.uri
      : savedAvatarUri,
    loadOriginalAvatar,
    savedStatusText,
    revertAvatar,
    revertStatusText,
    removeAvatar,
    selectedAvatar,
    editedAvatarCrop,
    setAvatarCrop,
    avatarRemovalPending,
    cancelPendingActions,
    saving,
    saveProfile,
    saveStatusText,
    recordActivity,
  };
}

export type UserProfileViewModel = ReturnType<typeof useUserProfileViewModel>;
