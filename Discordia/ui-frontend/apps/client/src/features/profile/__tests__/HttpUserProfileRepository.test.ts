import {ApiClient} from '@discordia/api-client';
import type {CompactProfile, UserProfileResponse} from '@discordia/contracts';

import {HttpUserProfileRepository} from '../data/HttpUserProfileRepository';
import type {ProfileCacheAccess} from '../../../shared/cache/UserProfileCache';

function setup(responseBody: UserProfileResponse, cache?: ProfileCacheAccess) {
  const fetchFn = jest.fn().mockResolvedValue({
    ok: true,
    status: 200,
    text: async () => JSON.stringify(responseBody),
  });
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    tokenStore: {
      getAccessToken: () => 'test-access-token',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
    fetchFn,
  });
  const effectiveCache: ProfileCacheAccess = cache ?? {
    get: jest.fn().mockResolvedValue(null),
    saveProfile: jest.fn().mockResolvedValue(undefined),
    saveAvatar: jest.fn().mockResolvedValue(null),
    removeAvatar: jest.fn().mockResolvedValue(undefined),
  };
  return {
    repository: new HttpUserProfileRepository(
      client,
      'NovaUser',
      effectiveCache,
    ),
    fetchFn,
  };
}

const profileResponse: UserProfileResponse = {
  profileId: 'profile-1',
  username: 'novauser',
  alias: 'Nova',
  description: 'Hola, soy Nova',
  state: 'ONLINE',
  statusText: 'Jugando ajedrez',
  metadata: {
    createdAt: '2024-01-01T00:00:00.000Z',
    updatedAt: '2024-01-02T00:00:00.000Z',
    deletedAt: null,
  },
  email: 'nova@ejemplo.com',
};

describe('HttpUserProfileRepository', () => {
  it('conserva la caché y muestra el color si el endpoint de avatar falla transitoriamente', async () => {
    const cached = {
      username: 'novauser',
      alias: 'Anterior',
      state: 'idle' as const,
      description: 'Bio anterior',
      fallbackColor: '#AB12EF',
      photo: 'blob:local-avatar',
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue(cached),
      saveProfile: jest.fn().mockResolvedValue(undefined),
      saveAvatar: jest.fn().mockResolvedValue(null),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve(
        url.endsWith('/avatar')
          ? {ok: false, status: 503, text: async () => ''}
          : {
              ok: true,
              status: 200,
              text: async () => JSON.stringify(profileResponse),
            },
      ),
    );

    const profile = await repository.getUserProfile();
    expect(profile).toMatchObject({
      alias: 'Nova',
      photo: 'blob:local-avatar',
      fallbackColor: '#AB12EF',
      avatarCrop: null,
    });
    expect(cache.saveProfile).not.toHaveBeenCalled();
    expect(cache.removeAvatar).not.toHaveBeenCalled();
  });

  it('conserva los bytes y metadatos cacheados si la descarga falla por desconexión', async () => {
    const cached = {
      username: 'novauser',
      alias: 'Nova',
      state: 'online' as const,
      description: 'Bio anterior',
      fallbackColor: '#AB12EF',
      photo: 'blob:local-avatar',
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue(cached),
      saveProfile: jest.fn().mockResolvedValue(undefined),
      saveAvatar: jest.fn().mockResolvedValue('blob:local-avatar'),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {
                  url: 'https://storage.example/signed',
                  fallbackColor: '#AB12EF',
                }
              : profileResponse,
          ),
      }),
    );
    const download = jest
      .spyOn(global, 'fetch')
      .mockRejectedValue(new Error('sin red'));
    try {
      const profile = await repository.getUserProfile();
      expect(profile.photo).toBe('blob:local-avatar');
      expect(cache.removeAvatar).not.toHaveBeenCalled();
      expect(cache.saveProfile).not.toHaveBeenCalled();
      expect(download).toHaveBeenCalledWith('https://storage.example/signed');
    } finally {
      download.mockRestore();
    }
  });

  it('consulta avatar y color junto al perfil propio', async () => {
    const {repository, fetchFn} = setup(profileResponse);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {
                  uploadId: 'upload-1',
                  url: 'https://storage.example/avatar',
                  expiresAt: '2026-10-16T21:05:00Z',
                  fallbackColor: '#AB12EF',
                  crop: {
                    width: 800,
                    height: 600,
                    centerX: 5000,
                    centerY: 5000,
                    radius: 8000,
                  },
                }
              : profileResponse,
          ),
      }),
    );

    const download = jest.spyOn(global, 'fetch').mockResolvedValue({
      ok: true,
      blob: async () => ({size: 100}) as Blob,
    } as Response);
    try {
      const profile = await repository.getUserProfile();

      expect(profile.photo).toBe('https://storage.example/avatar');
      expect(profile.fallbackColor).toBe('#AB12EF');
      expect(profile.avatarUploadId).toBe('upload-1');
      expect(profile.avatarCrop).toEqual({
        width: 800,
        height: 600,
        centerX: 5000,
        centerY: 5000,
        radius: 8000,
      });
      expect(fetchFn).toHaveBeenCalledWith(
        'https://gateway.example/api/v1/users/profiles/novauser/avatar',
        expect.objectContaining({method: 'GET'}),
      );
    } finally {
      download.mockRestore();
    }
  });

  it('guarda primero el perfil compacto para poder cachear la primera foto y su crop', async () => {
    let hasMetadata = false;
    const crop = {
      width: 800,
      height: 600,
      centerX: 5000,
      centerY: 5000,
      radius: 8000,
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue(null),
      saveProfile: jest.fn(async () => {
        hasMetadata = true;
      }),
      saveAvatar: jest.fn(async () => (hasMetadata ? 'blob:avatar' : null)),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {
                  uploadId: 'upload-1',
                  url: 'https://storage.example/avatar',
                  fallbackColor: '#AB12EF',
                  crop,
                }
              : profileResponse,
          ),
      }),
    );
    const download = jest.spyOn(global, 'fetch').mockResolvedValue({
      ok: true,
      blob: async () => ({size: 100}) as Blob,
    } as Response);
    try {
      const profile = await repository.getUserProfile();
      expect(profile.photo).toBe('blob:avatar');
      expect(profile.avatarCrop).toEqual(crop);
      expect(cache.saveProfile).toHaveBeenLastCalledWith(
        expect.objectContaining({avatarCrop: crop}),
      );
    } finally {
      download.mockRestore();
    }
  });

  it('envía color y eliminación solo al endpoint de avatar propio', async () => {
    const {repository, fetchFn} = setup(profileResponse);

    await repository.updateAvatarColor('#AB12EF');
    await repository.deleteAvatar();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/novauser/avatar',
      {
        method: 'PATCH',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({fallbackColor: '#AB12EF'}),
      },
    );
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/novauser/avatar',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  const avatarWebp = () => {
    const bytes = Uint8Array.from(
      Buffer.from(
        'UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA',
        'base64',
      ),
    );
    return {size: bytes.length, arrayBuffer: async () => bytes.buffer} as Blob;
  };

  it('sube bytes a GCS con los headers firmados y sin bearer', async () => {
    const {repository, fetchFn} = setup(profileResponse);
    fetchFn.mockResolvedValue({
      ok: true,
      status: 200,
      text: async () =>
        JSON.stringify({
          uploadId: 'upload-1',
          method: 'PUT',
          url: 'https://storage.example/upload',
          expiresAt: new Date(Date.now() + 300_000).toISOString(),
          headers: {
            'Content-Type': 'image/webp',
            'x-goog-if-generation-match': '0',
            'x-goog-content-length-range': '1,5000000',
          },
        }),
    });
    const put = jest
      .spyOn(global, 'fetch')
      .mockResolvedValue({ok: true} as Response);
    const blob = avatarWebp();
    const readBytes = jest.spyOn(blob, 'arrayBuffer');
    try {
      await expect(
        repository.validateAvatarSelection({blob, mimeType: 'image/webp'}),
      ).resolves.toBeNull();
      await repository.uploadAvatar({
        uri: '',
        fileName: 'avatar.webp',
        mimeType: 'image/webp',
        blob,
        crop: {
          width: 800,
          height: 600,
          centerX: 5000,
          centerY: 5000,
          radius: 8000,
        },
      });
      expect(fetchFn).toHaveBeenCalledWith(
        'https://gateway.example/api/v1/users/profiles/novauser/avatar',
        expect.objectContaining({
          method: 'POST',
          body: JSON.stringify({
            contentType: 'image/webp',
            crop: {
              width: 800,
              height: 600,
              centerX: 5000,
              centerY: 5000,
              radius: 8000,
            },
          }),
        }),
      );
      expect(readBytes).toHaveBeenCalledTimes(1);
      expect(put).toHaveBeenCalledWith('https://storage.example/upload', {
        method: 'PUT',
        body: blob,
        headers: {
          'Content-Type': 'image/webp',
          'x-goog-if-generation-match': '0',
          'x-goog-content-length-range': '1,5000000',
        },
      });
    } finally {
      put.mockRestore();
    }
  });

  it.each(['REJECTED', 'EXPIRED', 'VALID'] as const)(
    'muestra el Blob al completar el PUT y concilia el intento %s',
    async status => {
      const cache: ProfileCacheAccess = {
        get: jest.fn().mockResolvedValue(null),
        saveProfile: jest.fn().mockResolvedValue(undefined),
        saveAvatar: jest.fn().mockResolvedValue('local:avatar-confirmado'),
        removeAvatar: jest.fn().mockResolvedValue(undefined),
        saveAvatarAttempt: jest.fn().mockResolvedValue(undefined),
        clearAvatarAttempt: jest.fn().mockResolvedValue(undefined),
      };
      const {repository, fetchFn} = setup(profileResponse, cache);
      const confirmed = () => ({
        uploadId: status === 'VALID' ? 'nuevo' : 'anterior',
        url: 'https://storage.example/approved',
        fallbackColor: '#123456',
      });
      fetchFn.mockImplementation(async (url: string, request: RequestInit) => ({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            request.method === 'POST'
              ? {
                  uploadId: 'nuevo',
                  method: 'PUT',
                  url: 'https://storage.example/upload',
                  expiresAt: new Date(Date.now() + 300_000).toISOString(),
                  headers: {},
                }
              : url.endsWith('/attempts/nuevo')
                ? {uploadId: 'nuevo', status}
                : url.endsWith('/avatar')
                  ? confirmed()
                  : profileResponse,
          ),
      }));
      const storage = jest.spyOn(global, 'fetch').mockResolvedValue({
        ok: true,
        blob: async () => avatarWebp(),
      } as Response);
      try {
        const blob = avatarWebp();
        const result = await repository.uploadAvatar({
          uri: 'file:///avatar.webp',
          fileName: 'avatar.webp',
          mimeType: 'image/webp',
          blob,
        });
        expect(result).toEqual({uploadId: 'nuevo'});
        expect(repository.avatarPresentation.value).toMatchObject({
          uploadId: 'nuevo',
          uri: 'file:///avatar.webp',
          pending: true,
        });
        expect(cache.saveAvatarAttempt).toHaveBeenCalledWith(
          expect.objectContaining({
            uploadId: 'nuevo',
            nextCheckAt: expect.any(Number),
            visible: true,
          }),
          blob,
        );
        await repository.getUserProfile();
        expect(
          fetchFn.mock.calls.some(
            ([url, request]) =>
              url.endsWith('/avatar') && request.method === 'GET',
          ),
        ).toBe(false);
        await repository.reconcileAvatarAttempt('atrasado');
        expect(repository.avatarPresentation.value?.pending).toBe(true);
        await repository.reconcileAvatarAttempt('nuevo');
        expect(cache.clearAvatarAttempt).toHaveBeenCalledWith(
          'nuevo',
          status !== 'VALID',
        );
        expect(repository.avatarPresentation.value).toMatchObject({
          uploadId: status === 'VALID' ? 'nuevo' : 'anterior',
          uri:
            status === 'VALID'
              ? 'file:///avatar.webp'
              : 'local:avatar-confirmado',
          pending: false,
        });
      } finally {
        repository.dispose();
        storage.mockRestore();
      }
    },
  );

  it('retoma un intento persistido y consulta solo el estado hasta que venza el plazo', async () => {
    jest.useFakeTimers();
    const interval = 3 * 60 * 60 * 1000;
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue(null),
      saveProfile: jest.fn().mockResolvedValue(undefined),
      saveAvatar: jest.fn().mockResolvedValue(null),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
      readAvatarAttempt: jest.fn().mockResolvedValue({
        attempt: {
          uploadId: 'nuevo',
          confirmedUploadId: 'anterior',
          crop: null,
          visible: true,
          nextCheckAt: Date.now() + interval,
        },
        uri: 'local:avatar-pendiente',
      }),
      saveAvatarAttempt: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation(async (url: string) => ({
      ok: true,
      status: 200,
      text: async () =>
        JSON.stringify(
          url.endsWith('/attempts/nuevo')
            ? {uploadId: 'nuevo', status: 'UNCONFIRMED'}
            : profileResponse,
        ),
    }));
    try {
      await repository.getUserProfile();
      expect(repository.avatarPresentation.value?.uri).toBe(
        'local:avatar-pendiente',
      );
      repository.setAvatarTrackingActive(true);
      await jest.advanceTimersByTimeAsync(interval - 1);
      expect(fetchFn).toHaveBeenCalledTimes(1);
      await jest.advanceTimersByTimeAsync(1);
      expect(fetchFn).toHaveBeenCalledTimes(2);
      expect(fetchFn.mock.calls[1]?.[0]).toContain('/avatar/attempts/nuevo');
      expect(repository.avatarPresentation.value?.pending).toBe(true);
      repository.setAvatarTrackingActive(false);
      await jest.advanceTimersByTimeAsync(interval);
      expect(fetchFn).toHaveBeenCalledTimes(2);
    } finally {
      repository.dispose();
      jest.useRealTimers();
    }
  });

  it.each(['replace', 'delete'] as const)(
    'descarta el estado tardío del primer candidato después de %s',
    async action => {
      const {repository, fetchFn} = setup(profileResponse);
      const storage = jest
        .spyOn(global, 'fetch')
        .mockResolvedValue({ok: true} as Response);
      let release!: () => void;
      const waitForAttempt = new Promise<void>(resolve => {
        release = resolve;
      });
      let started!: () => void;
      const attemptRequested = new Promise<void>(resolve => {
        started = resolve;
      });
      let uploads = 0;
      fetchFn.mockImplementation(async (url: string, request: RequestInit) => {
        if (url.endsWith('/attempts/1')) {
          started();
          await waitForAttempt;
          return {
            ok: true,
            status: 200,
            text: async () =>
              JSON.stringify({uploadId: '1', status: 'REJECTED'}),
          };
        }
        if (request.method === 'DELETE') return {ok: true, status: 204};
        if (request.method !== 'POST')
          throw new Error('Request de avatar inesperado');
        const uploadId = String(++uploads);
        return {
          ok: true,
          status: 200,
          text: async () =>
            JSON.stringify({
              uploadId,
              method: 'PUT',
              url: 'https://storage.example/upload',
              expiresAt: new Date(Date.now() + 300_000).toISOString(),
              headers: {},
            }),
        };
      });
      const image = (part: string) => ({
        uri: `file:///${part}.webp`,
        fileName: `${part}.webp`,
        mimeType: 'image/webp' as const,
        blob: avatarWebp(),
      });
      try {
        await repository.uploadAvatar(image('primera'));
        const check = repository.reconcileAvatarAttempt('1');
        await attemptRequested;
        if (action === 'replace')
          await repository.uploadAvatar(image('segunda'));
        else await repository.deleteAvatar();
        release();
        await check;

        expect(repository.avatarPresentation.value).toMatchObject(
          action === 'replace'
            ? {uploadId: '2', uri: 'file:///segunda.webp', pending: true}
            : {uploadId: null, uri: null, pending: false},
        );
      } finally {
        release();
        repository.dispose();
        storage.mockRestore();
      }
    },
  );

  it('no pide URL ni hace PUT para archivos inválidos', async () => {
    const {repository, fetchFn} = setup(profileResponse);
    const put = jest
      .spyOn(global, 'fetch')
      .mockResolvedValue({ok: true} as Response);
    try {
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'avatar.svg',
          mimeType: 'image/png',
          blob: {size: 100} as Blob,
        }),
      ).rejects.toThrow();
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'avatar.png',
          mimeType: 'image/png',
          blob: {size: 5_000_001} as Blob,
        }),
      ).rejects.toThrow();
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'avatar.png',
          mimeType: 'image/png',
          blob: {size: 100} as Blob,
          width: 5_001,
          height: 3_000,
        }),
      ).rejects.toThrow('dimensiones');
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'renombrado.png',
          mimeType: 'image/png',
          blob: avatarWebp(),
        }),
      ).rejects.toThrow('válido');
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'truncado.webp',
          mimeType: 'image/webp',
          blob: {
            size: 5,
            arrayBuffer: async () => new Uint8Array([82, 73, 70, 70, 0]).buffer,
          } as Blob,
        }),
      ).rejects.toThrow('válido');
      expect(fetchFn).not.toHaveBeenCalled();
      expect(put).not.toHaveBeenCalled();
    } finally {
      put.mockRestore();
    }
  });

  it('no usa una URL vencida', async () => {
    const {repository, fetchFn} = setup(profileResponse);
    fetchFn.mockResolvedValue({
      ok: true,
      status: 200,
      text: async () =>
        JSON.stringify({
          uploadId: 'upload-1',
          method: 'PUT',
          url: 'https://storage.example/upload',
          expiresAt: new Date(Date.now() - 1000).toISOString(),
          headers: {'Content-Type': 'image/png'},
        }),
    });
    const put = jest
      .spyOn(global, 'fetch')
      .mockResolvedValue({ok: true} as Response);
    try {
      await expect(
        repository.uploadAvatar({
          uri: '',
          fileName: 'avatar.webp',
          mimeType: 'image/webp',
          blob: avatarWebp(),
        }),
      ).rejects.toThrow('venció');
      expect(put).not.toHaveBeenCalled();
    } finally {
      put.mockRestore();
    }
  });
  it('hace GET al username normalizado a minúsculas y mapea la respuesta', async () => {
    const {repository, fetchFn} = setup(profileResponse);

    const profile = await repository.getUserProfile();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/novauser',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
    expect(profile).toEqual({
      profileId: 'profile-1',
      username: 'novauser',
      alias: 'Nova',
      email: 'nova@ejemplo.com',
      description: 'Hola, soy Nova',
      photo: '',
      avatarUploadId: null,
      avatarCrop: null,
      fallbackColor: '#5865F2',
      createdAt: '2024-01-01T00:00:00.000Z',
      statusText: 'Jugando ajedrez',
      state: 'online',
    });
  });

  it('no envía email a quienes no son dueños del perfil', async () => {
    const {repository} = setup({...profileResponse, email: undefined});

    const profile = await repository.getUserProfile();

    expect(profile.email).toBe('');
  });

  it('normaliza statusText nulo a cadena vacía', async () => {
    const {repository} = setup({...profileResponse, statusText: null});

    const profile = await repository.getUserProfile();

    expect(profile.statusText).toBe('');
  });

  it('hace PATCH con los campos editables que recibe, sin foto', async () => {
    const {repository, fetchFn} = setup(profileResponse);

    await repository.updateUserProfile({
      alias: 'NuevoNombre',
      description: 'Nueva descripción',
      statusText: 'Jugando ajedrez',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/novauser',
      {
        method: 'PATCH',
        headers: {
          'Content-Type': 'application/json',
          Authorization: 'Bearer test-access-token',
        },
        body: JSON.stringify({
          alias: 'NuevoNombre',
          description: 'Nueva descripción',
          statusText: 'Jugando ajedrez',
        }),
      },
    );
  });

  it('envía el recorte del avatar vigente en PATCH y lo guarda en la caché compacta', async () => {
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue({
        username: 'novauser',
        alias: 'Nova',
        description: '',
        state: 'online',
        fallbackColor: '#AB12EF',
        photo: 'blob:avatar',
      }),
      saveProfile: jest.fn().mockResolvedValue(undefined),
      saveAvatar: jest.fn().mockResolvedValue(null),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    const avatarCrop = {
      uploadId: '11111111-1111-4111-8111-111111111111',
      width: 800,
      height: 600,
      centerX: 4500,
      centerY: 5000,
      radius: 7000,
    };

    await repository.updateUserProfile({avatarCrop});

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/novauser',
      expect.objectContaining({
        method: 'PATCH',
        body: JSON.stringify({avatarCrop}),
      }),
    );
    expect(cache.saveProfile).toHaveBeenCalledWith(
      expect.objectContaining({
        avatarCrop: {
          width: 800,
          height: 600,
          centerX: 4500,
          centerY: 5000,
          radius: 7000,
        },
      }),
    );
  });

  it('rechaza un círculo fuera de la imagen antes de llamar a POST o PATCH', async () => {
    const {repository, fetchFn} = setup(profileResponse);
    const invalid = {
      width: 800,
      height: 600,
      centerX: 0,
      centerY: 5000,
      radius: 8000,
    };
    await expect(
      repository.updateUserProfile({
        avatarCrop: {
          uploadId: '11111111-1111-4111-8111-111111111111',
          ...invalid,
        },
      }),
    ).rejects.toThrow('recorte');
    await expect(
      repository.uploadAvatar({
        uri: '',
        fileName: 'avatar.webp',
        mimeType: 'image/webp',
        blob: {size: 100} as Blob,
        crop: invalid,
      }),
    ).rejects.toThrow('recorte');
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('actualiza la descripción cacheada al guardar el perfil y conserva el texto al cambiar el color', async () => {
    let cached: CompactProfile = {
      username: 'novauser',
      alias: 'Nova',
      description: 'Bio anterior',
      state: 'online',
      fallbackColor: '#AB12EF',
      photo: null,
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn(async () => cached),
      saveProfile: jest.fn(async profile => {
        cached = {...cached, ...profile};
      }),
      saveAvatar: jest.fn().mockResolvedValue(null),
      removeAvatar: jest.fn().mockResolvedValue(undefined),
    };
    const {repository, fetchFn} = setup(
      {...profileResponse, description: 'Bio nueva'},
      cache,
    );
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          url.endsWith('/avatar')
            ? ''
            : JSON.stringify({...profileResponse, description: 'Bio nueva'}),
      }),
    );

    await repository.updateUserProfile({description: 'Bio nueva'});
    expect(cache.saveProfile).toHaveBeenCalledWith(
      expect.objectContaining({description: 'Bio nueva'}),
    );
    await repository.updateAvatarColor('#123456');
    expect(cache.saveProfile).toHaveBeenLastCalledWith(
      expect.objectContaining({
        description: 'Bio nueva',
        fallbackColor: '#123456',
      }),
    );
  });

  it('mapea DO_NOT_DISTURB al state do-not-disturb', async () => {
    const {repository} = setup({...profileResponse, state: 'DO_NOT_DISTURB'});

    const profile = await repository.getUserProfile();

    expect(profile.state).toBe('do-not-disturb');
  });
});

it.each([404, 410])(
  'borra la foto anterior y su recorte si GCS responde %s',
  async status => {
    const crop = {
      width: 800,
      height: 600,
      centerX: 4500,
      centerY: 5000,
      radius: 7000,
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue({
        username: 'novauser',
        alias: 'Nova',
        description: '',
        state: 'online',
        fallbackColor: '#123456',
        photo: 'blob:old-avatar',
        avatarCrop: crop,
      }),
      saveProfile: jest.fn().mockResolvedValue(undefined),
      saveAvatar: jest.fn(),
      removeAvatar: jest.fn(),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {
                  uploadId: 'new-upload',
                  url: 'https://storage.example/new',
                  fallbackColor: '#123456',
                  crop: null,
                }
              : profileResponse,
          ),
      }),
    );
    const download = jest
      .spyOn(global, 'fetch')
      .mockResolvedValue({ok: false, status} as Response);
    try {
      expect(await repository.getUserProfile()).toMatchObject({
        photo: '',
        avatarCrop: null,
        avatarUploadId: null,
      });
      expect(cache.saveProfile).toHaveBeenCalledWith(
        expect.objectContaining({avatarCrop: null}),
      );
      expect(cache.removeAvatar).toHaveBeenCalledTimes(1);
    } finally {
      download.mockRestore();
    }
  },
);

it.each([401, 403, 429, 500, 503])(
  'no elimina la caché ni su recorte por un fallo HTTP %s en GCS',
  async status => {
    const crop = {
      width: 800,
      height: 600,
      centerX: 4500,
      centerY: 5000,
      radius: 7000,
    };
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue({
        username: 'novauser',
        alias: 'Nova',
        description: '',
        state: 'online',
        fallbackColor: '#123456',
        photo: 'blob:old-avatar',
        avatarCrop: crop,
      }),
      saveProfile: jest.fn(),
      saveAvatar: jest.fn(),
      removeAvatar: jest.fn(),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {
                  uploadId: 'upload-1',
                  url: 'https://storage.example/avatar',
                  fallbackColor: '#123456',
                  crop,
                }
              : profileResponse,
          ),
      }),
    );
    const download = jest
      .spyOn(global, 'fetch')
      .mockResolvedValue({ok: false, status} as Response);
    try {
      expect(await repository.getUserProfile()).toMatchObject({
        photo: 'blob:old-avatar',
        avatarCrop: crop,
        fallbackColor: '#123456',
        avatarUploadId: null,
      });
      expect(cache.removeAvatar).not.toHaveBeenCalled();
      expect(cache.saveProfile).not.toHaveBeenCalled();
      expect(cache.saveAvatar).not.toHaveBeenCalled();
    } finally {
      download.mockRestore();
    }
  },
);

it.each([404, 410])(
  'limpia foto y recorte si el endpoint de avatar responde %s',
  async status => {
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue({
        username: 'novauser',
        alias: 'Nova',
        description: '',
        state: 'online',
        fallbackColor: '#123456',
        photo: 'blob:old-avatar',
      }),
      saveProfile: jest.fn(),
      saveAvatar: jest.fn(),
      removeAvatar: jest.fn(),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve(
        url.endsWith('/avatar')
          ? {ok: false, status, text: async () => ''}
          : {
              ok: true,
              status: 200,
              text: async () => JSON.stringify(profileResponse),
            },
      ),
    );
    expect(await repository.getUserProfile()).toMatchObject({
      photo: '',
      avatarCrop: null,
    });
    expect(cache.removeAvatar).toHaveBeenCalledTimes(1);
    expect(cache.saveProfile).toHaveBeenCalledWith(
      expect.objectContaining({avatarCrop: null}),
    );
  },
);

it.each([
  {remote: '#ABCDEF', cached: '#123456', expected: '#ABCDEF'},
  {remote: null, cached: '#123456', expected: '#123456'},
  {remote: null, cached: null, expected: '#5865F2'},
])(
  'elige el color en orden servidor, caché y default: $expected',
  async ({remote, cached, expected}) => {
    const cache: ProfileCacheAccess = {
      get: jest.fn().mockResolvedValue(
        cached
          ? {
              username: 'novauser',
              alias: 'Nova',
              description: '',
              state: 'online',
              fallbackColor: cached,
              photo: null,
            }
          : null,
      ),
      saveProfile: jest.fn(),
      saveAvatar: jest.fn(),
      removeAvatar: jest.fn(),
    };
    const {repository, fetchFn} = setup(profileResponse, cache);
    fetchFn.mockImplementation((url: string) =>
      Promise.resolve({
        ok: true,
        status: 200,
        text: async () =>
          JSON.stringify(
            url.endsWith('/avatar')
              ? {url: null, fallbackColor: remote}
              : profileResponse,
          ),
      }),
    );
    expect(await repository.getUserProfile()).toMatchObject({
      photo: '',
      fallbackColor: expected,
    });
  },
);
