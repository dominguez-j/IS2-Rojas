import {ApiError} from '@discordia/api-client';
import {act, renderHook} from '@testing-library/react-native';

import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import type {DirectMessageConversation} from '../../server/model/ServerModel';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import {useStartDirectMessage} from '../viewmodel/useStartDirectMessage';

const profile: CachedPublicProfile = {
  username: 'fede',
  profileId: 'profile-fede',
  alias: 'Fede Rojas',
  description: 'Disponible',
  state: 'online',
  statusText: 'Programando',
  createdAt: '2024-01-01T00:00:00.000Z',
  fallbackColor: '#123456',
  avatarUploadId: null,
  avatarCrop: null,
  thumbnailUri: 'blob:tn-fede',
};

function buildPublicProfiles(
  overrides: Partial<PublicProfileRepository> = {},
): PublicProfileRepository {
  return {
    getCachedProfile: jest.fn().mockResolvedValue(null),
    summaryFor: jest.fn(),
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    getProfileSummary: jest.fn().mockResolvedValue(profile),
    getProfile: jest.fn(),
    dispose: jest.fn(),
    ...overrides,
  } as unknown as PublicProfileRepository;
}

async function renderStart({
  publicProfiles = buildPublicProfiles(),
  currentUsername = 'lucia',
  conversations = [],
}: {
  publicProfiles?: PublicProfileRepository;
  currentUsername?: string | null;
  conversations?: DirectMessageConversation[];
} = {}) {
  return {
    publicProfiles,
    ...(await renderHook(() =>
      useStartDirectMessage({
        publicProfiles,
        currentUsername,
        conversations,
      }),
    )),
  };
}

describe('useStartDirectMessage', () => {
  it('devuelve la conversación existente sin consultar el perfil público', async () => {
    const existing: DirectMessageConversation = {
      id: 'dm-1',
      username: 'mica',
      name: 'Mica',
      initials: 'MI',
      color: '#123456',
      state: 'online',
    };
    const {result, publicProfiles} = await renderStart({
      conversations: [existing],
    });

    let conversation: DirectMessageConversation | null = null;
    await act(async () => {
      conversation = await result.current.start('  MICA ');
    });

    expect(conversation).toBe(existing);
    expect(publicProfiles.getProfileSummary).not.toHaveBeenCalled();
  });

  it('arma un borrador local con los datos del perfil', async () => {
    const {result, publicProfiles} = await renderStart();

    let conversation: DirectMessageConversation | null = null;
    await act(async () => {
      conversation = await result.current.start('  @Fede ');
    });

    expect(publicProfiles.getProfileSummary).toHaveBeenCalledWith('fede');
    expect(conversation).toMatchObject({
      id: 'draft:fede',
      username: 'fede',
      name: 'Fede Rojas',
      color: '#123456',
      state: 'online',
      photo: 'blob:tn-fede',
      description: 'Disponible',
    });
  });

  it('no permite iniciar un mensaje directo con uno mismo', async () => {
    const {result, publicProfiles} = await renderStart();

    let conversation: DirectMessageConversation | null = null;
    await act(async () => {
      conversation = await result.current.start('lucia');
    });

    expect(conversation).toBeNull();
    expect(result.current.error).toBe('No podés iniciarte un mensaje directo');
    expect(publicProfiles.getProfileSummary).not.toHaveBeenCalled();
  });

  it('avisa cuando el usuario no existe', async () => {
    const publicProfiles = buildPublicProfiles({
      getProfileSummary: jest.fn().mockRejectedValue(new ApiError(404, {})),
    });
    const {result} = await renderStart({publicProfiles});

    let conversation: DirectMessageConversation | null = null;
    await act(async () => {
      conversation = await result.current.start('nadie');
    });

    expect(conversation).toBeNull();
    expect(result.current.error).toBe('No existe un usuario con ese nombre');
  });

  it('avisa cuando no se pudo verificar el usuario', async () => {
    const publicProfiles = buildPublicProfiles({
      getProfileSummary: jest.fn().mockRejectedValue(new Error('network')),
    });
    const {result} = await renderStart({publicProfiles});

    let conversation: DirectMessageConversation | null = null;
    await act(async () => {
      conversation = await result.current.start('fede');
    });

    expect(conversation).toBeNull();
    expect(result.current.error).toBe('No se pudo verificar el usuario');
  });

  it('valida que el username no esté vacío y respete el largo del backend', async () => {
    const {result, publicProfiles} = await renderStart();

    await act(async () => {
      expect(await result.current.start('   ')).toBeNull();
    });
    expect(result.current.error).toBe('Escribí un nombre de usuario');

    await act(async () => {
      expect(await result.current.start('ab')).toBeNull();
    });
    expect(result.current.error).toBe(
      'El nombre de usuario debe tener al menos 3 caracteres',
    );
    expect(publicProfiles.getProfileSummary).not.toHaveBeenCalled();
  });

  it('limpia el error al pedirlo', async () => {
    const {result} = await renderStart();

    await act(async () => {
      await result.current.start('  ');
    });
    expect(result.current.error).not.toBeNull();

    await act(async () => {
      result.current.clearError();
    });
    expect(result.current.error).toBeNull();
  });
});
