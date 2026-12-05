import {act, renderHook} from '@testing-library/react-native';

import type {UpdateUserProfileRequest} from '@discordia/contracts';

import {USER_IDLE_TIMEOUT_MS, type UserProfileRepository} from '../types';
import {useUserProfileViewModel} from '../useUserProfileViewModel';
import {pickAvatarImage} from '../pickAvatarImage';

jest.mock('../pickAvatarImage', () => ({pickAvatarImage: jest.fn()}));

const DEFAULT_PROFILE = {
  profileId: '00000000-0000-0000-0000-000000000001',
  username: 'testuser',
  alias: 'testuser',
  email: 'test@example.com',
  description: 'Este es mi perfil de prueba',
  photo: '',
  createdAt: '2024-01-01',
  statusText: '',
  state: 'online' as const,
};

const repository: UserProfileRepository = {
  getUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
  updateUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
};

describe('useUserProfileViewModel auto state', () => {
  beforeEach(() => {
    jest.useFakeTimers();
  });

  describe('useUserProfileViewModel profile loading', () => {
    it('muestra la copia local mientras llega el perfil real y la conserva si falla la consulta', async () => {
      const cached = {
        username: 'testuser',
        alias: 'Alias guardado',
        state: 'idle' as const,
        description: 'Bio guardada',
        fallbackColor: '#123456',
        photo: 'file:///avatar.jpg',
      };
      let rejectRemote!: (reason: Error) => void;
      const profileRepository: UserProfileRepository = {
        getCompactProfile: jest.fn().mockResolvedValue(cached),
        getUserProfile: jest.fn(
          () =>
            new Promise((_, reject) => {
              rejectRemote = reject;
            }),
        ),
        updateUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );
      let pending!: Promise<void>;
      await act(async () => {
        pending = result.current.loadProfile();
        await Promise.resolve();
        await Promise.resolve();
      });
      expect(result.current.compactProfile).toEqual(cached);
      expect(result.current.userProfile).toBeNull();
      await act(async () => {
        rejectRemote(new Error('sin red'));
        await pending;
      });
      expect(result.current.compactProfile).toEqual(cached);
      expect(result.current.error).toBe('No se pudo cargar el perfil.');
    });

    it('loads and exposes the profile returned by the repository', async () => {
      const remoteProfile = {
        ...DEFAULT_PROFILE,
        username: 'nova',
        alias: 'Nova',
      };
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile: jest.fn().mockResolvedValue(remoteProfile),
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );

      await act(async () => {
        await result.current.loadProfile();
      });

      expect(profileRepository.getUserProfile).toHaveBeenCalledTimes(1);
      expect(result.current.userProfile?.username).toBe('nova');
      expect(result.current.userProfile?.alias).toBe('Nova');
    });

    it('toma el statusText que devuelve el GET en lugar de conservar el local', async () => {
      const remoteProfile = {...DEFAULT_PROFILE, statusText: 'Jugando ajedrez'};
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile: jest.fn().mockResolvedValue(remoteProfile),
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );

      await act(async () => {
        await result.current.loadProfile();
      });

      expect(result.current.userProfile?.statusText).toBe('Jugando ajedrez');
      expect(result.current.savedStatusText).toBe('Jugando ajedrez');
    });

    it('deduplicates concurrent loads for the same repository without caching completed results', async () => {
      const remoteProfile = {
        ...DEFAULT_PROFILE,
        username: 'nova',
        alias: 'Nova',
      };
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile: jest.fn().mockResolvedValue(remoteProfile),
      };
      const {result} = await renderHook(() => ({
        first: useUserProfileViewModel(profileRepository),
        second: useUserProfileViewModel(profileRepository),
      }));

      await act(async () => {
        await Promise.all([
          result.current.first.loadProfile(),
          result.current.second.loadProfile(),
        ]);
      });
      expect(profileRepository.getUserProfile).toHaveBeenCalledTimes(1);
      expect(result.current.first.userProfile?.alias).toBe('Nova');
      expect(result.current.second.userProfile?.alias).toBe('Nova');

      await act(async () => {
        await result.current.first.loadProfile();
      });
      expect(profileRepository.getUserProfile).toHaveBeenCalledTimes(2);
    });

    it('ignores a profile response from a repository replaced while loading', async () => {
      const oldProfile = {...DEFAULT_PROFILE, alias: 'Old'};
      const currentProfile = {...DEFAULT_PROFILE, alias: 'Current'};
      let resolveOldProfile!: (profile: typeof oldProfile) => void;
      const oldRepository: UserProfileRepository = {
        getUserProfile: jest.fn(
          () =>
            new Promise(resolve => {
              resolveOldProfile = resolve;
            }),
        ),
        updateUserProfile: jest.fn().mockResolvedValue(oldProfile),
      };
      const currentRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(currentProfile),
        updateUserProfile: jest.fn().mockResolvedValue(currentProfile),
      };
      type Props = {profileRepository: UserProfileRepository | null};
      const {result, rerender} = await renderHook<
        ReturnType<typeof useUserProfileViewModel>,
        Props
      >(({profileRepository}) => useUserProfileViewModel(profileRepository), {
        initialProps: {profileRepository: oldRepository},
      });
      let oldLoad!: Promise<void>;
      await act(async () => {
        oldLoad = result.current.loadProfile();
        await Promise.resolve();
      });

      await rerender({profileRepository: currentRepository});
      await act(async () => {
        await result.current.loadProfile();
      });
      await act(async () => {
        resolveOldProfile(oldProfile);
        await oldLoad;
      });

      expect(result.current.userProfile?.alias).toBe('Current');
    });

    it('surfaces the missing-username condition instead of silently skipping load/save', async () => {
      const {result} = await renderHook(() => useUserProfileViewModel(null));

      await act(async () => {
        await result.current.loadProfile();
      });
      expect(result.current.error).toBe(
        'No se pudo determinar el username para cargar el perfil.',
      );

      await act(async () => {
        await result.current.saveProfile({
          username: 'testuser',
          alias: 'testuser',
          description: '',
          state: 'online',
        });
      });
      expect(result.current.error).toBe(
        'No se pudo determinar el username para guardar el perfil.',
      );
    });
  });

  describe('useUserProfileViewModel saveProfile', () => {
    it('deja la eliminación de la foto pendiente hasta Guardar y permite revertirla', async () => {
      const remoteProfile = {
        ...DEFAULT_PROFILE,
        photo: 'https://storage.example/avatar',
      };
      const deleteAvatar = jest.fn().mockResolvedValue(undefined);
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        deleteAvatar,
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );
      await act(async () => {
        await result.current.loadProfile();
      });
      await act(async () => {
        await result.current.removeAvatar();
      });

      expect(deleteAvatar).not.toHaveBeenCalled();
      expect(result.current.avatarUri).toBeNull();
      expect(result.current.savedAvatarUri).toBe(remoteProfile.photo);
      expect(result.current.userProfile?.photo).toBe('');

      await act(async () => {
        result.current.revertAvatar();
      });
      expect(result.current.avatarUri).toBe(remoteProfile.photo);
      expect(result.current.userProfile?.photo).toBe(remoteProfile.photo);
      expect(deleteAvatar).not.toHaveBeenCalled();

      await act(async () => {
        await result.current.removeAvatar();
      });
      await act(async () => {
        await result.current.saveProfile({
          username: remoteProfile.username,
          alias: remoteProfile.alias,
          description: remoteProfile.description,
          state: remoteProfile.state,
        });
      });
      expect(deleteAvatar).toHaveBeenCalledTimes(1);
      expect(result.current.savedAvatarUri).toBeNull();
    });

    it('rechaza una imagen fuera del límite antes de preparar el recorte', async () => {
      jest.mocked(pickAvatarImage).mockResolvedValueOnce({
        ok: true,
        image: {
          uri: 'file:///avatar.webp',
          fileName: 'avatar.webp',
          mimeType: 'image/webp',
          blob: {size: 100} as Blob,
          width: 5_001,
          height: 3_000,
        },
      });
      const {result} = await renderHook(() => useUserProfileViewModel(null));
      await act(async () => {
        await expect(result.current.pickAvatar()).resolves.toEqual({
          ok: false,
          reason: 'dimensions-too-large',
        });
      });
      expect(result.current.selectedAvatar).toBeNull();
    });

    it('muestra la imagen elegida en el borrador y espera aprobación tras subirla', async () => {
      const remoteProfile = {
        ...DEFAULT_PROFILE,
        photo: 'https://storage.example/current',
      };
      const uploadAvatar = jest.fn().mockResolvedValue(undefined);
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        uploadAvatar,
      };
      const image = {
        uri: 'file:///avatar.webp',
        fileName: 'avatar.webp',
        mimeType: 'image/webp' as const,
        blob: {size: 100} as Blob,
      };
      (pickAvatarImage as jest.Mock).mockResolvedValueOnce({ok: true, image});
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );
      await act(async () => {
        await result.current.loadProfile();
      });
      await act(async () => {
        await result.current.pickAvatar();
      });
      expect(result.current.avatarUri).toBe(image.uri);
      await act(async () => {
        await result.current.saveProfile({
          username: 'testuser',
          alias: 'testuser',
          description: '',
          state: 'online',
        });
      });
      expect(uploadAvatar).toHaveBeenCalledWith(image);
      expect(result.current.avatarUri).toBe(remoteProfile.photo);
      expect(result.current.selectedAvatar).toBeNull();
    });
    it('asocia el crop del avatar vigente a su uploadId al guardar', async () => {
      const remoteProfile = {
        ...DEFAULT_PROFILE,
        photo: 'file:///avatar.webp',
        avatarUploadId: '11111111-1111-4111-8111-111111111111',
      };
      const updateUserProfile = jest.fn().mockResolvedValue(remoteProfile);
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile,
      };
      const crop = {
        width: 800,
        height: 600,
        centerX: 4500,
        centerY: 5000,
        radius: 7000,
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );
      await act(async () => {
        await result.current.loadProfile();
      });
      await act(async () => {
        result.current.setAvatarCrop(crop);
      });
      await act(async () => {
        await result.current.saveProfile({
          username: 'testuser',
          alias: 'testuser',
          description: '',
          state: 'online',
        });
      });
      expect(updateUserProfile).toHaveBeenCalledWith(
        expect.objectContaining({
          avatarCrop: {...crop, uploadId: remoteProfile.avatarUploadId},
        }),
      );
      expect(result.current.userProfile?.avatarCrop).toEqual(crop);
    });
    it('ignora un error de guardado que llega después de cerrar el perfil', async () => {
      let rejectUpdate!: (reason: Error) => void;
      const updateUserProfile = jest.fn().mockImplementation(
        () =>
          new Promise((_, reject) => {
            rejectUpdate = reject;
          }),
      );
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
        updateUserProfile,
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );
      let saving!: Promise<boolean>;
      await act(async () => {
        saving = result.current.saveProfile({
          username: 'testuser',
          alias: 'Nuevo alias',
          description: '',
          state: 'online',
        });
      });
      await act(async () => {
        result.current.cancelPendingActions();
        rejectUpdate(new Error('network'));
        await saving;
      });
      expect(result.current.error).toBeNull();
    });
    it('envía statusText y state DO_NOT_DISTURB en el PATCH', async () => {
      const remoteProfile = {...DEFAULT_PROFILE, statusText: 'Jugando ajedrez'};
      const updateUserProfile = jest.fn().mockResolvedValue(remoteProfile);
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile,
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );

      await act(async () => {
        await result.current.loadProfile();
      });
      await act(async () => {
        result.current.saveStatusText('En una reunión');
      });
      await act(async () => {
        await result.current.saveProfile({
          username: 'testuser',
          alias: 'Nova',
          description: 'Hola',
          state: 'do-not-disturb',
        });
      });

      expect(updateUserProfile).toHaveBeenCalledWith({
        alias: 'Nova',
        description: 'Hola',
        statusText: 'En una reunión',
        state: 'DO_NOT_DISTURB',
      });
      // La respuesta del PATCH manda: `savedStatusText` refleja lo persistido.
      expect(result.current.savedStatusText).toBe('Jugando ajedrez');
    });

    it('envía el state elegido tal cual: invisible viaja como HIDDEN', async () => {
      const remoteProfile = {...DEFAULT_PROFILE};
      const updateUserProfile = jest.fn().mockResolvedValue(remoteProfile);
      const profileRepository: UserProfileRepository = {
        getUserProfile: jest.fn().mockResolvedValue(remoteProfile),
        updateUserProfile,
      };
      const {result} = await renderHook(() =>
        useUserProfileViewModel(profileRepository),
      );

      await act(async () => {
        await result.current.saveProfile({
          username: 'testuser',
          alias: 'testuser',
          description: '',
          state: 'hidden',
        });
      });

      expect(updateUserProfile).toHaveBeenCalledWith({
        alias: 'testuser',
        description: '',
        statusText: '',
        state: 'HIDDEN',
      });
    });
  });

  afterEach(() => {
    jest.useRealTimers();
    jest.clearAllMocks();
  });

  /** Repositorio con las reglas de user-service para `stateSource`. */
  function inactivityRepository(): UserProfileRepository & {
    updateUserProfile: jest.Mock;
  } {
    let current = {...DEFAULT_PROFILE, stateSource: 'MANUAL' as const} as Omit<
      typeof DEFAULT_PROFILE,
      'state'
    > & {
      state: 'online' | 'idle' | 'do-not-disturb' | 'hidden';
      stateSource: 'MANUAL' | 'INACTIVITY';
    };
    const toClient = {
      ONLINE: 'online',
      IDLE: 'idle',
      DO_NOT_DISTURB: 'do-not-disturb',
      HIDDEN: 'hidden',
    } as const;
    return {
      getUserProfile: jest.fn(async () => current),
      updateUserProfile: jest.fn(async (changes: UpdateUserProfileRequest) => {
        const requested = changes.state ? toClient[changes.state] : undefined;
        const automaticIdle =
          current.state === 'idle' && current.stateSource === 'INACTIVITY';
        if (changes.stateSource === 'INACTIVITY') {
          if (
            requested === 'idle' &&
            (current.state === 'online' || automaticIdle)
          ) {
            current = {...current, state: 'idle', stateSource: 'INACTIVITY'};
          } else if (requested === 'online' && automaticIdle) {
            current = {...current, state: 'online', stateSource: 'MANUAL'};
          }
        } else if (requested) {
          current = {...current, state: requested, stateSource: 'MANUAL'};
        }
        return current;
      }),
    };
  }

  it('pasa a ausente por inactividad con el mismo PATCH y vuelve con la actividad', async () => {
    const profiles = inactivityRepository();
    const {result} = await renderHook(() => useUserProfileViewModel(profiles));
    await act(async () => {
      await result.current.loadProfile();
    });

    await act(async () => {
      jest.advanceTimersByTime(USER_IDLE_TIMEOUT_MS);
    });
    expect(profiles.updateUserProfile).toHaveBeenLastCalledWith({
      state: 'IDLE',
      stateSource: 'INACTIVITY',
    });
    expect(result.current.userProfile?.state).toBe('idle');

    await act(async () => {
      result.current.recordActivity();
    });
    expect(profiles.updateUserProfile).toHaveBeenLastCalledWith({
      state: 'ONLINE',
      stateSource: 'INACTIVITY',
    });
    expect(result.current.userProfile?.state).toBe('online');
  });

  it('reinicia la espera con cada actividad y respeta el tiempo configurado', async () => {
    const profiles = inactivityRepository();
    const {result} = await renderHook(() =>
      useUserProfileViewModel(profiles, {idleTimeoutMs: 60_000}),
    );
    await act(async () => {
      await result.current.loadProfile();
    });

    await act(async () => {
      jest.advanceTimersByTime(59_000);
    });
    await act(async () => {
      result.current.recordActivity();
    });
    await act(async () => {
      jest.advanceTimersByTime(59_000);
    });
    expect(profiles.updateUserProfile).not.toHaveBeenCalled();

    await act(async () => {
      jest.advanceTimersByTime(1000);
    });
    expect(result.current.userProfile?.state).toBe('idle');
  });

  it('no revierte a en línea un ausente elegido a mano', async () => {
    const profiles = inactivityRepository();
    const {result} = await renderHook(() => useUserProfileViewModel(profiles));
    await act(async () => {
      await result.current.loadProfile();
    });

    await act(async () => {
      await result.current.saveProfile({
        username: 'testuser',
        alias: 'testuser',
        description: 'Este es mi perfil de prueba',
        state: 'idle',
      });
    });
    profiles.updateUserProfile.mockClear();
    await act(async () => {
      result.current.recordActivity();
    });

    expect(profiles.updateUserProfile).not.toHaveBeenCalled();
    expect(result.current.userProfile?.state).toBe('idle');
  });

  it('guardar otros datos no convierte en manual un ausente automático', async () => {
    const profiles = inactivityRepository();
    const {result} = await renderHook(() => useUserProfileViewModel(profiles));
    await act(async () => {
      await result.current.loadProfile();
    });
    await act(async () => {
      jest.advanceTimersByTime(USER_IDLE_TIMEOUT_MS);
    });

    await act(async () => {
      await result.current.saveProfile({
        username: 'testuser',
        alias: 'Nuevo alias',
        description: 'Este es mi perfil de prueba',
        state: 'idle',
      });
    });

    expect(profiles.updateUserProfile).toHaveBeenLastCalledWith(
      expect.not.objectContaining({state: expect.anything()}),
    );
  });

  it('si falla el PATCH por inactividad conserva el estado y reintenta después', async () => {
    const profiles = inactivityRepository();
    profiles.updateUserProfile.mockRejectedValueOnce(new Error('sin red'));
    const {result} = await renderHook(() => useUserProfileViewModel(profiles));
    await act(async () => {
      await result.current.loadProfile();
    });

    await act(async () => {
      jest.advanceTimersByTime(USER_IDLE_TIMEOUT_MS);
    });
    expect(result.current.userProfile?.state).toBe('online');

    await act(async () => {
      result.current.recordActivity();
    });
    await act(async () => {
      jest.advanceTimersByTime(USER_IDLE_TIMEOUT_MS);
    });
    expect(result.current.userProfile?.state).toBe('idle');
  });
});

it('asigna a la imagen nueva su propio círculo centrado y no el del avatar anterior', async () => {
  const previous = {
    ...DEFAULT_PROFILE,
    photo: 'file:///old.webp',
    avatarCrop: {
      width: 800,
      height: 600,
      centerX: 4500,
      centerY: 5000,
      radius: 7000,
    },
  };
  const uploadAvatar = jest.fn().mockResolvedValue(undefined);
  const profileRepository: UserProfileRepository = {
    getUserProfile: jest.fn().mockResolvedValue(previous),
    updateUserProfile: jest.fn().mockResolvedValue(previous),
    uploadAvatar,
  };
  (pickAvatarImage as jest.Mock).mockResolvedValueOnce({
    ok: true,
    image: {
      uri: 'file:///new.webp',
      fileName: 'new.webp',
      mimeType: 'image/webp',
      blob: {size: 100},
      width: 600,
      height: 900,
    },
  });
  const {result} = await renderHook(() =>
    useUserProfileViewModel(profileRepository),
  );
  await act(async () => {
    await result.current.loadProfile();
  });
  await act(async () => {
    await result.current.pickAvatar();
  });
  const crop = {
    width: 600,
    height: 900,
    centerX: 5000,
    centerY: 5000,
    radius: 10000,
  };
  expect(result.current.selectedAvatar?.crop).toEqual(crop);
  await act(async () => {
    await result.current.saveProfile({
      username: 'testuser',
      alias: 'testuser',
      description: '',
      state: 'online',
    });
  });
  expect(uploadAvatar).toHaveBeenCalledWith(expect.objectContaining({crop}));
  expect(result.current.userProfile?.avatarCrop).toEqual(previous.avatarCrop);
  expect(result.current.avatarUri).toBe(previous.photo);
});

it('descarta una selección que termina después de cerrar el perfil', async () => {
  let resolvePick!: (value: unknown) => void;
  (pickAvatarImage as jest.Mock).mockImplementationOnce(
    () =>
      new Promise(resolve => {
        resolvePick = resolve;
      }),
  );
  const {result} = await renderHook(() => useUserProfileViewModel(repository));
  let picking!: ReturnType<typeof result.current.pickAvatar>;
  await act(async () => {
    picking = result.current.pickAvatar();
  });
  await act(async () => {
    result.current.cancelPendingActions();
    resolvePick({
      ok: true,
      image: {
        uri: 'file:///late.webp',
        fileName: 'late.webp',
        mimeType: 'image/webp',
        blob: {size: 100},
        width: 100,
        height: 100,
      },
    });
    expect(await picking).toEqual({ok: false, reason: 'canceled'});
  });
  expect(result.current.selectedAvatar).toBeNull();
});

it('descarta el selector pendiente cuando se desmonta la sesión del perfil', async () => {
  let resolvePick!: (value: unknown) => void;
  (pickAvatarImage as jest.Mock).mockImplementationOnce(
    () =>
      new Promise(resolve => {
        resolvePick = resolve;
      }),
  );
  const view = await renderHook(() => useUserProfileViewModel(repository));
  let picking!: ReturnType<typeof view.result.current.pickAvatar>;
  await act(async () => {
    picking = view.result.current.pickAvatar();
  });
  await view.unmount();
  resolvePick({
    ok: true,
    image: {
      uri: 'file:///late.webp',
      fileName: 'late.webp',
      mimeType: 'image/webp',
      blob: {size: 100},
      width: 100,
      height: 100,
    },
  });
  expect(await picking).toEqual({ok: false, reason: 'canceled'});
});
