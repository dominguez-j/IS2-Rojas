import {signal} from '@preact/signals-react';
import {act, renderHook, waitFor} from '@testing-library/react-native';
import type {ReactNode} from 'react';

import type {
  OwnAvatarPresentation,
  UserProfileRepository,
} from '@discordia/design-system';
import {
  ProfileProvider,
  useProfile,
  usePublicThumbnail,
} from '../ProfileProvider';

it('entrega el resumen mientras carga y luego lo reemplaza por el perfil remoto', async () => {
  const crop = {
    width: 800,
    height: 600,
    centerX: 4500,
    centerY: 5000,
    radius: 7000,
  };
  let resolveRemote!: (
    profile: Awaited<ReturnType<UserProfileRepository['getUserProfile']>>,
  ) => void;
  const repository: UserProfileRepository = {
    getCompactProfile: jest.fn().mockResolvedValue({
      username: 'ana',
      alias: 'Alias anterior',
      description: 'Bio anterior',
      state: 'idle',
      fallbackColor: '#123456',
      photo: 'local:avatar',
      avatarCrop: crop,
    }),
    getUserProfile: jest.fn(
      () =>
        new Promise<
          Awaited<ReturnType<UserProfileRepository['getUserProfile']>>
        >(resolve => {
          resolveRemote = resolve;
        }),
    ),
    updateUserProfile: jest.fn(),
  };
  const {result} = await renderHook(() => useProfile(), {
    wrapper: ({children}: {children: ReactNode}) => (
      <ProfileProvider repository={repository}>{children}</ProfileProvider>
    ),
  });

  await waitFor(() =>
    expect(result.current.compactProfile.data?.alias).toBe('Alias anterior'),
  );
  expect(result.current.compactProfile.data?.avatarCrop).toEqual(crop);
  expect(result.current.compactProfile.isLoading).toBe(false);
  expect(result.current.fullProfile.isLoading).toBe(true);

  await act(async () => {
    resolveRemote({
      profileId: 'profile-1',
      username: 'ana',
      alias: 'Alias nuevo',
      email: 'ana@example.com',
      description: 'Bio nueva',
      photo: 'remote:avatar',
      fallbackColor: '#654321',
      avatarCrop: {...crop, radius: 6000},
      createdAt: '2024-01-01',
      statusText: '',
      state: 'online',
    });
  });
  await waitFor(() =>
    expect(result.current.fullProfile.data?.alias).toBe('Alias nuevo'),
  );
  expect(result.current.compactProfile.data).toMatchObject({
    alias: 'Alias nuevo',
    description: 'Bio nueva',
    photo: 'remote:avatar',
    state: 'online',
    avatarCrop: {...crop, radius: 6000},
  });
});

it('superpone el candidato en el perfil y las miniaturas propias de la cuenta activa', async () => {
  const avatarPresentation = signal<OwnAvatarPresentation | null>(null);
  const repository: UserProfileRepository = {
    avatarPresentation,
    getUserProfile: jest.fn().mockResolvedValue({
      profileId: 'profile-1',
      username: 'ana',
      email: 'ana@example.com',
      alias: 'Ana',
      description: '',
      photo: 'local:confirmado',
      avatarUploadId: 'confirmado',
      createdAt: '2024-01-01',
      statusText: '',
      state: 'online',
    }),
    updateUserProfile: jest.fn(),
  };
  const {result} = await renderHook(
    () => ({
      profile: useProfile(),
      own: usePublicThumbnail('ANA'),
      other: usePublicThumbnail('bob'),
    }),
    {
      wrapper: ({children}: {children: ReactNode}) => (
        <ProfileProvider repository={repository}>{children}</ProfileProvider>
      ),
    },
  );

  await waitFor(() =>
    expect(result.current.profile.compactProfile.data?.photo).toBe(
      'local:confirmado',
    ),
  );
  await act(async () => {
    avatarPresentation.value = {
      uploadId: 'nuevo',
      uri: 'local:pendiente',
      crop: null,
      pending: true,
    };
  });

  expect(result.current.profile.fullProfile.data?.photo).toBe(
    'local:pendiente',
  );
  expect(result.current.profile.viewModel.avatarUri).toBe('local:pendiente');
  expect(result.current.profile.fullProfile.data?.avatarUploadId).toBe(
    'confirmado',
  );
  expect(result.current.profile.compactProfile.data?.photo).toBe(
    'local:pendiente',
  );
  expect(result.current.own).toMatchObject({
    avatarUploadId: 'nuevo',
    thumbnailUri: 'local:pendiente',
  });
  expect(result.current.other).toBeNull();
});
