import {computed, signal} from '@preact/signals-react';
import {act, renderHook} from '@testing-library/react-native';

import type {
  ReadableStore,
  RefreshOutcome,
  UserProfileRepository,
  UserProfileSnapshot,
} from '../types';
import {useUserProfileViewModel} from '../useUserProfileViewModel';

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

const cached = {
  username: 'testuser',
  alias: 'Alias guardado',
  description: 'Bio guardada',
  state: 'idle' as const,
  fallbackColor: '#123456',
  photo: 'file:///avatar.jpg',
};

type StoreState = {
  value: UserProfileSnapshot | null;
  lastValue: UserProfileSnapshot | null;
  error: unknown;
  lastError: unknown;
  isLoading: boolean;
};

function createStore() {
  const state = signal<StoreState>({
    value: null,
    lastValue: null,
    error: null,
    lastError: null,
    isLoading: false,
  });

  const store: ReadableStore<UserProfileSnapshot> = {
    value: computed(() => state.value.value),
    lastValue: computed(() => state.value.lastValue),
    error: computed(() => state.value.error),
    lastError: computed(() => state.value.lastError),
    isLoading: computed(() => state.value.isLoading),
  };

  return {
    store,
    push(snapshot: UserProfileSnapshot) {
      state.value = {
        ...state.value,
        value: snapshot,
        lastValue: snapshot,
        error: null,
      };
    },
    loading(isLoading: boolean) {
      state.value = {...state.value, isLoading};
    },
    fail(error: unknown) {
      state.value = {...state.value, error, lastError: error};
    },
    clearError() {
      state.value = {...state.value, error: null};
    },
  };
}

describe('useUserProfileViewModel con store reactivo', () => {
  it('muestra la caché, conserva el loading y reemplaza por el remoto sin tocar el borrador local', async () => {
    const reactive = createStore();
    let resolveRefresh!: (outcome: RefreshOutcome<UserProfileSnapshot>) => void;
    const refreshProfile = jest.fn(
      () =>
        new Promise<RefreshOutcome<UserProfileSnapshot>>(resolve => {
          resolveRefresh = resolve;
        }),
    );
    const repository: UserProfileRepository = {
      profileStore: reactive.store,
      refreshProfile,
      clearProfileError: jest.fn(() => reactive.clearError()),
      getUserProfile: jest.fn(),
      updateUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
    };
    const {result} = await renderHook(() =>
      useUserProfileViewModel(repository),
    );

    let load!: Promise<void>;
    await act(async () => {
      load = result.current.loadProfile();
      reactive.loading(true);
    });

    expect(refreshProfile).toHaveBeenCalledTimes(1);
    expect(result.current.userProfile).toBeNull();
    expect(result.current.loading).toBe(true);

    await act(async () => {
      reactive.push({source: 'cache', profile: cached});
    });

    expect(result.current.compactProfile?.alias).toBe('Alias guardado');
    expect(result.current.userProfile).toBeNull();
    expect(result.current.loading).toBe(true);

    const remote = {
      ...DEFAULT_PROFILE,
      alias: 'Nova',
      photo: 'file:///remote.jpg',
    };
    await act(async () => {
      reactive.push({source: 'remote', profile: remote});
      reactive.loading(false);
      resolveRefresh({
        status: 'success',
        value: {source: 'remote', profile: remote},
      });
    });
    await load;

    expect(result.current.userProfile?.alias).toBe('Nova');
    expect(result.current.compactProfile).toBeNull();
    expect(result.current.avatarUri).toBe('file:///remote.jpg');
    expect(result.current.savedStatusText).toBe(remote.statusText);
    expect(result.current.profileRevision).toBe(1);
    expect(result.current.loading).toBe(false);
  });

  it('mantiene la caché visible y expone el error del store cuando falla el remoto', async () => {
    const reactive = createStore();
    let resolveRefresh!: (outcome: RefreshOutcome<UserProfileSnapshot>) => void;
    const repository: UserProfileRepository = {
      profileStore: reactive.store,
      refreshProfile: jest.fn(
        () =>
          new Promise<RefreshOutcome<UserProfileSnapshot>>(resolve => {
            resolveRefresh = resolve;
          }),
      ),
      clearProfileError: jest.fn(() => reactive.clearError()),
      getUserProfile: jest.fn(),
      updateUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
    };
    const {result} = await renderHook(() =>
      useUserProfileViewModel(repository),
    );

    let load!: Promise<void>;
    await act(async () => {
      load = result.current.loadProfile();
      reactive.loading(true);
      reactive.push({source: 'cache', profile: cached});
    });

    await act(async () => {
      reactive.fail(new Error('sin red'));
      reactive.loading(false);
      resolveRefresh({status: 'error', error: new Error('sin red')});
    });
    await load;

    expect(result.current.userProfile).toBeNull();
    expect(result.current.compactProfile?.alias).toBe('Alias guardado');
    expect(result.current.error).toBe('No se pudo cargar el perfil.');
    expect(result.current.loading).toBe(false);

    await act(async () => {
      result.current.clearError();
    });

    expect(result.current.error).toBeNull();
    expect(repository.clearProfileError).toHaveBeenCalledTimes(1);
  });

  it('no deja la vista sin perfil en el render donde el remoto reemplaza a la caché', async () => {
    const reactive = createStore();
    const repository: UserProfileRepository = {
      profileStore: reactive.store,
      refreshProfile: jest.fn(
        () => new Promise<RefreshOutcome<UserProfileSnapshot>>(() => {}),
      ),
      clearProfileError: jest.fn(() => reactive.clearError()),
      getUserProfile: jest.fn(),
      updateUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
    };
    const renders: {compact: string | null; full: string | null}[] = [];
    const {result} = await renderHook(() => {
      const viewModel = useUserProfileViewModel(repository);
      renders.push({
        compact: viewModel.compactProfile?.alias ?? null,
        full: viewModel.userProfile?.alias ?? null,
      });
      return viewModel;
    });

    await act(async () => {
      void result.current.loadProfile();
      reactive.push({source: 'cache', profile: cached});
    });
    expect(result.current.compactProfile?.alias).toBe('Alias guardado');

    renders.length = 0;
    const remote = {
      ...DEFAULT_PROFILE,
      alias: 'Nova',
      photo: 'file:///remote.jpg',
    };
    await act(async () => {
      reactive.push({source: 'remote', profile: remote});
    });

    // Entre la caché y el perfil remoto hay al menos un render; ninguno puede
    // quedarse sin compacto ni completo, porque el footer pintaría el fallback.
    expect(renders.length).toBeGreaterThan(0);
    expect(
      renders.every(render => render.compact !== null || render.full !== null),
    ).toBe(true);
    expect(result.current.userProfile?.alias).toBe('Nova');
    expect(result.current.compactProfile).toBeNull();
  });
});
