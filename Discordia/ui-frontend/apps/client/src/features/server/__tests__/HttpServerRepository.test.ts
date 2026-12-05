import type {ServerListCacheAccess} from '../model/ServerListDirectory';
import {ApiClient, ApiError} from '@discordia/api-client';
import type {
  CategoryResponse,
  ChannelResponse,
  ChannelWithPermissionsResponse,
  ServerChannelsResponse,
  ServerResponse,
  UserProfileResponse,
} from '@discordia/contracts';
import {
  MEMBER_HIERARCHY_VIOLATION_TYPE,
  mapUserProfileStateToState,
} from '@discordia/contracts';

import {
  HttpServerRepository,
  serverColor,
  serverInitials,
  toChannelCategories,
} from '../data/HttpServerRepository';
import {
  ReportAlreadyPendingError,
  ServerAccessDeniedError,
  ServerNotFoundError,
} from '../model/ServerErrors';
import type {ServerRepository} from '../model/ServerRepository';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';

const devsClub: ServerResponse = {
  serverId: '01a0cf38-c96c-7cc1-86a4-ac40b76eab9d',
  name: 'Devs Club',
  description: 'test',
  ownerUsername: 'mateo',
  createdAt: '2026-09-23T17:03:20.293253Z',
  updatedAt: '2026-09-23T17:03:20.293253Z',
  defaultRoleId: null,
};

function channel(overrides: Partial<ChannelResponse>): ChannelResponse {
  return {
    channelId: 'c-1',
    serverId: devsClub.serverId,
    categoryId: null,
    position: 0,
    name: 'general',
    topic: null,
    type: 'TEXT',
    createdAt: '2026-09-23T17:03:20.293253Z',
    ...overrides,
  };
}

function category(overrides: Partial<CategoryResponse>): CategoryResponse {
  return {
    categoryId: 'cat-1',
    serverId: devsClub.serverId,
    name: 'categoria',
    position: 0,
    createdAt: '2026-09-23T17:03:20.293253Z',
    ...overrides,
  };
}

/** Como el backend real: cada canal del layout viaja con los permisos del viewer. */
function boxed(channel: ChannelResponse): ChannelWithPermissionsResponse {
  return {channel, myPermissions: ['send_messages', 'view_channels']};
}

function buildFallback(): ServerRepository {
  return {
    listServers: jest.fn(),
    getServerDetail: jest.fn(),
    updateServer: jest.fn(),
    moveChannelToCategory: jest.fn(),
    reorderCategory: jest.fn(),
    deleteServer: jest.fn(),
    deleteCategory: jest.fn(),
    updateCategory: jest.fn(),
    listServerMembers: jest.fn().mockResolvedValue([]),
    kickMember: jest.fn().mockResolvedValue(undefined),
    leaveServer: jest.fn().mockResolvedValue(undefined),
    banMember: jest.fn().mockResolvedValue(undefined),
    unbanMember: jest.fn().mockResolvedValue(undefined),
    listBans: jest.fn().mockResolvedValue([]),
    muteMember: jest.fn().mockResolvedValue({}),
    unmuteMember: jest.fn().mockResolvedValue(undefined),
    listMutedMembers: jest.fn().mockResolvedValue([]),
    listMessagesAround: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
    listMessagesAfter: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
      hasNewer: false,
    }),
    getBlockedWords: jest.fn().mockResolvedValue([]),
    updateBlockedWords: jest.fn().mockResolvedValue([]),
    listAuditLog: jest.fn().mockResolvedValue([]),
    createReport: jest.fn(),
    listReports: jest.fn().mockResolvedValue([]),
    resolveReport: jest.fn(),
    listMessages: jest.fn().mockResolvedValue({
      items: [],
      nextBefore: null,
      nextAfter: null,
    }),
    searchMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendMessage: jest.fn(),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    editMessage: jest.fn(),
    deleteMessage: jest.fn(),
    toggleReaction: jest.fn(),
    listDirectMessages: jest.fn().mockResolvedValue([]),
  };
}

function response(status: number, body: unknown) {
  return {
    ok: status >= 200 && status < 300,
    status,
    text: async () => JSON.stringify(body),
  };
}

function setup(status: number, body: unknown) {
  return setupWithFetch(jest.fn().mockResolvedValue(response(status, body)));
}

/** Responde según el path pedido: `{'/servers/x': [200, body]}`. */
function setupByPath(routes: Record<string, [number, unknown]>) {
  return setupWithFetch(
    jest.fn().mockImplementation(async (url: string) => {
      const path = url.replace('https://gateway.example', '');
      const route = routes[path];
      return route ? response(...route) : response(404, {error: 'not found'});
    }),
  );
}

function setupWithFetch(fetchFn: jest.Mock) {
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
  const fallback = buildFallback();
  return {
    repository: new HttpServerRepository(client, fallback),
    fetchFn,
    fallback,
  };
}

describe('HttpServerRepository', () => {
  it('listServers pide los servidores del usuario con token y los mapea', async () => {
    const {repository, fetchFn} = setup(200, [devsClub]);

    const servers = await repository.listServers();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
    expect(servers).toEqual([
      {
        id: devsClub.serverId,
        name: 'Devs Club',
        label: 'DC',
        color: serverColor(devsClub.serverId),
        defaultRoleId: null,
        ownerUsername: 'mateo',
      },
    ]);
  });

  it('listServers devuelve [] si el usuario no pertenece a ningún servidor', async () => {
    const {repository} = setup(200, []);

    await expect(repository.listServers()).resolves.toEqual([]);
  });

  it.each([401, 500])('listServers propaga el error HTTP %i', async status => {
    const {repository} = setup(status, {error: 'boom'});

    await expect(repository.listServers()).rejects.toBeInstanceOf(ApiError);
  });

  it('deleteServer elimina el servidor con token y resuelve sin cuerpo', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.deleteServer('dv')).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('updateServer hace PATCH y devuelve el resumen actualizado', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const {repository, fetchFn} = setupByPath({
      [serverPath]: [200, {...devsClub, name: 'Nuevo nombre'}],
    });

    const updated = await repository.updateServer(devsClub.serverId, {
      name: 'Nuevo nombre',
      description: 'nueva',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example${serverPath}`,
      {
        method: 'PATCH',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({name: 'Nuevo nombre', description: 'nueva'}),
      },
    );
    expect(updated).toEqual({
      id: devsClub.serverId,
      name: 'Nuevo nombre',
      label: 'NN',
      color: serverColor(devsClub.serverId),
      defaultRoleId: null,
      ownerUsername: 'mateo',
    });
  });

  it('updateServer traduce el 403 a un error de permisos', async () => {
    const {repository} = setup(403, {error: 'no permitido'});

    await expect(
      repository.updateServer('dv', {name: 'x'}),
    ).rejects.toBeInstanceOf(ServerAccessDeniedError);
  });

  it('deleteServer traduce el 403 a un error de permisos', async () => {
    const {repository} = setup(403, {error: 'no permitido'});

    await expect(repository.deleteServer('dv')).rejects.toBeInstanceOf(
      ServerAccessDeniedError,
    );
  });

  it('deleteServer propaga otros errores HTTP como ApiError', async () => {
    const {repository} = setup(404, {error: 'no existe'});

    await expect(repository.deleteServer('dv')).rejects.toBeInstanceOf(
      ApiError,
    );
  });

  it('moveChannelToCategory hace PUT con categoryId y position', async () => {
    const {repository, fetchFn} = setup(
      200,
      channel({categoryId: 'cat-a', position: 2}),
    );

    await expect(
      repository.moveChannelToCategory('c-1', 'cat-a', 2),
    ).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/channels/c-1/category',
      {
        method: 'PUT',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({categoryId: 'cat-a', position: 2}),
      },
    );
  });

  it('moveChannelToCategory mueve a la sección general con categoryId null', async () => {
    const {repository, fetchFn} = setup(200, channel({}));

    await repository.moveChannelToCategory('c-1', null, 0);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/channels/c-1/category',
      {
        method: 'PUT',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({categoryId: null, position: 0}),
      },
    );
  });

  it('moveChannelToCategory traduce el 403 a un error de permisos', async () => {
    const {repository} = setup(403, {error: 'no permitido'});

    await expect(
      repository.moveChannelToCategory('c-1', 'cat-a', 0),
    ).rejects.toBeInstanceOf(ServerAccessDeniedError);
  });

  it('reorderCategory hace PATCH con position', async () => {
    const {repository, fetchFn} = setup(200, category({position: 1}));

    await expect(
      repository.reorderCategory('cat-a', 1),
    ).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/categories/cat-a',
      {
        method: 'PATCH',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({position: 1}),
      },
    );
  });

  it('getServerDetail trae el servidor y sus canales reales', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const layout: ServerChannelsResponse = {
      categories: [],
      uncategorized: [
        boxed(
          channel({
            channelId: 'c-1',
            name: 'general',
            topic: 'charla',
            position: 0,
          }),
        ),
        boxed(
          channel({channelId: 'c-2', name: 'sala', type: 'VOICE', position: 1}),
        ),
        boxed(channel({channelId: 'c-3', name: 'backend', position: 2})),
      ],
    };
    const {repository, fetchFn} = setupByPath({
      [serverPath]: [
        200,
        {...devsClub, myPermissions: ['manage_channels', 'view_channels']},
      ],
      [`${serverPath}/channels/grouped`]: [200, layout],
    });

    const detail = await repository.getServerDetail(devsClub.serverId);

    expect(fetchFn).toHaveBeenCalledWith(
      `https://gateway.example${serverPath}/channels/grouped`,
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
    expect(detail.id).toBe(devsClub.serverId);
    expect(detail.name).toBe('Devs Club');
    // Los permisos efectivos del detalle son los que el backend calculó para el usuario.
    expect(detail.myPermissions).toEqual(['manage_channels', 'view_channels']);
    expect(detail.categories).toEqual([
      {
        id: 'default',
        title: 'Sin categoría',
        index: 0,
        channels: [
          {
            id: 'c-1',
            name: 'general',
            kind: 'text',
            index: 0,
            topic: 'charla',
            myPermissions: ['send_messages', 'view_channels'],
          },
          {
            id: 'c-2',
            name: 'sala',
            kind: 'voice',
            index: 1,
            myPermissions: ['send_messages', 'view_channels'],
          },
          {
            id: 'c-3',
            name: 'backend',
            kind: 'text',
            index: 2,
            myPermissions: ['send_messages', 'view_channels'],
          },
        ],
      },
    ]);
  });

  it('getServerDetail conserva la categoría predeterminada cuando no hay canales', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const layout: ServerChannelsResponse = {categories: [], uncategorized: []};
    const {repository} = setupByPath({
      [serverPath]: [200, devsClub],
      [`${serverPath}/channels/grouped`]: [200, layout],
    });

    const detail = await repository.getServerDetail(devsClub.serverId);

    expect(detail.categories).toEqual([
      {id: 'default', title: 'Sin categoría', index: 0, channels: []},
    ]);
  });

  it('getServerDetail trae las categorías del back ordenadas por position', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const layout: ServerChannelsResponse = {
      categories: [
        {
          category: category({
            categoryId: 'cat-b',
            name: 'proyectos',
            position: 1,
          }),
          channels: [],
        },
        {
          category: category({
            categoryId: 'cat-a',
            name: 'comunidad',
            position: 0,
          }),
          channels: [],
        },
      ],
      uncategorized: [boxed(channel({channelId: 'c-1'}))],
    };
    const {repository} = setupByPath({
      [serverPath]: [200, devsClub],
      [`${serverPath}/channels/grouped`]: [200, layout],
    });

    const detail = await repository.getServerDetail(devsClub.serverId);

    expect(detail.categories.map(category => category.title)).toEqual([
      'Sin categoría',
      'comunidad',
      'proyectos',
    ]);
    expect(detail.categories.map(category => category.index)).toEqual([
      0, 1, 2,
    ]);
    expect(detail.categories[1]).toEqual({
      id: 'cat-a',
      title: 'comunidad',
      index: 1,
      channels: [],
    });
  });

  it('ubica los canales en su categoría del back y respeta position', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const layout: ServerChannelsResponse = {
      categories: [
        {
          category: category({
            categoryId: 'cat-a',
            name: 'desarrollo',
            position: 0,
          }),
          channels: [
            boxed(
              channel({
                channelId: 'c-3',
                name: 'backend',
                categoryId: 'cat-a',
                position: 0,
              }),
            ),
            boxed(
              channel({
                channelId: 'c-2',
                name: 'frontend',
                categoryId: 'cat-a',
                position: 1,
              }),
            ),
          ],
        },
      ],
      uncategorized: [
        boxed(channel({channelId: 'c-1', name: 'general', position: 0})),
      ],
    };
    const {repository} = setupByPath({
      [serverPath]: [200, devsClub],
      [`${serverPath}/channels/grouped`]: [200, layout],
    });

    const detail = await repository.getServerDetail(devsClub.serverId);

    expect(detail.categories.map(({id, index}) => [id, index])).toEqual([
      ['default', 0],
      ['cat-a', 1],
    ]);
    expect(
      detail.categories[0]?.channels.map(({id, index}) => [id, index]),
    ).toEqual([['c-1', 0]]);
    expect(
      detail.categories[1]?.channels.map(({id, index}) => [id, index]),
    ).toEqual([
      ['c-3', 0],
      ['c-2', 1],
    ]);
  });

  it('normaliza positions no densas (canales ocultos) a rango visible', async () => {
    // El backend numera sobre la lista completa: si el canal de posición 1 está oculto para el
    // usuario, los visibles llegan con saltos (0 y 2). El sidebar trabaja sobre la lista filtrada,
    // así que los indexes tienen que quedar densos (0 y 1) para que arrastre y teclado coincidan.
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const layout: ServerChannelsResponse = {
      categories: [
        {
          category: category({
            categoryId: 'cat-a',
            name: 'desarrollo',
            position: 0,
          }),
          channels: [
            boxed(
              channel({
                channelId: 'c-1',
                name: 'anuncios',
                categoryId: 'cat-a',
                position: 0,
              }),
            ),
            boxed(
              channel({
                channelId: 'c-2',
                name: 'backend',
                categoryId: 'cat-a',
                position: 2,
              }),
            ),
            boxed(
              channel({
                channelId: 'c-3',
                name: 'frontend',
                categoryId: 'cat-a',
                position: 3,
              }),
            ),
          ],
        },
      ],
      uncategorized: [
        boxed(channel({channelId: 'c-9', name: 'general', position: 4})),
      ],
    };
    const {repository} = setupByPath({
      [serverPath]: [200, devsClub],
      [`${serverPath}/channels/grouped`]: [200, layout],
    });

    const detail = await repository.getServerDetail(devsClub.serverId);

    expect(
      detail.categories[0]?.channels.map(({id, index}) => [id, index]),
    ).toEqual([['c-9', 0]]);
    expect(
      detail.categories[1]?.channels.map(({id, index}) => [id, index]),
    ).toEqual([
      ['c-1', 0],
      ['c-2', 1],
      ['c-3', 2],
    ]);
  });

  it('getServerDetail propaga el error si falla el layout', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const {repository} = setupByPath({
      [serverPath]: [200, devsClub],
      [`${serverPath}/channels/grouped`]: [500, {error: 'boom'}],
    });

    await expect(
      repository.getServerDetail(devsClub.serverId),
    ).rejects.toBeInstanceOf(ApiError);
  });

  it('getServerDetail traduce el 404 a ServerNotFoundError', async () => {
    const serverPath = `/api/v1/servers/${devsClub.serverId}`;
    const {repository} = setupByPath({
      [serverPath]: [404, {error: 'no existe'}],
      [`${serverPath}/channels/grouped`]: [
        200,
        {categories: [], uncategorized: []},
      ],
    });

    await expect(
      repository.getServerDetail(devsClub.serverId),
    ).rejects.toBeInstanceOf(ServerNotFoundError);
  });

  it('listServerMembers usa el resumen público con miniatura y no pide avatares completos', async () => {
    const member = {
      userId: '01a0c66e-8d20-759c-884b-3498c74c1829',
      username: 'nico',
      joinedAt: '2026-09-23T17:03:20.293253Z',
      roles: ['@everyone', 'Devs'],
    };
    const summary = {
      username: 'nico',
      profileId: 'profile-123',
      alias: 'Nico',
      description: 'Desarrollador backend',
      state: 'online' as const,
      statusText: 'Deployando',
      createdAt: '2026-01-15T10:00:00.000Z',
      fallbackColor: '#AB12EF',
      avatarUploadId: 'upload-1',
      avatarCrop: {
        width: 800,
        height: 600,
        centerX: 5000,
        centerY: 5000,
        radius: 8000,
      },
      thumbnailUri: 'blob:thumb-nico',
    };
    const publicProfiles = {
      getCachedProfile: jest.fn().mockResolvedValue(summary),
      refreshSummaries: jest.fn().mockResolvedValue(undefined),
      getProfileSummary: jest.fn(),
    } as unknown as PublicProfileRepository;
    const fetchFn = jest.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify([member]),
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
    const repository = new HttpServerRepository(
      client,
      buildFallback(),
      null,
      publicProfiles,
    );

    const members = await repository.listServerMembers('dv');

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/members',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
    expect(fetchFn).not.toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/nico/avatar',
      expect.anything(),
    );
    expect(publicProfiles.getCachedProfile).toHaveBeenCalledWith('nico');
    expect(publicProfiles.refreshSummaries).toHaveBeenCalledWith(['nico']);
    expect(publicProfiles.getProfileSummary).not.toHaveBeenCalled();
    expect(members).toEqual([
      {
        id: summary.profileId,
        name: summary.alias,
        initials: 'N',
        color: summary.fallbackColor,
        username: 'nico',
        photo: summary.thumbnailUri,
        avatarCrop: summary.avatarCrop,
        state: summary.state,
        description: summary.description,
        createdAt: summary.createdAt,
        statusText: summary.statusText,
        joinedAt: member.joinedAt,
        roles: member.roles,
      },
    ]);
  });

  it('sin catálogo público consulta solo el perfil liviano y deja la foto en null', async () => {
    const member = {
      userId: '01a0c66e-8d20-759c-884b-3498c74c1829',
      username: 'nico',
      joinedAt: '2026-09-23T17:03:20.293253Z',
      roles: ['@everyone'],
    };
    const fullProfile: UserProfileResponse = {
      profileId: 'profile-123',
      username: 'nico',
      alias: 'Nico',
      description: 'Desarrollador backend',
      state: 'ONLINE',
      statusText: 'Deployando',
      metadata: {
        createdAt: '2026-01-15T10:00:00.000Z',
        updatedAt: '2026-01-15T10:00:00.000Z',
        deletedAt: null,
      },
    };
    const {state} = mapUserProfileStateToState(fullProfile.state);
    const {repository, fetchFn} = setupByPath({
      '/api/v1/servers/dv/members': [200, [member]],
      '/api/v1/users/profiles/nico': [200, fullProfile],
    });

    const members = await repository.listServerMembers('dv');

    expect(fetchFn).toHaveBeenCalledTimes(2);
    expect(fetchFn).not.toHaveBeenCalledWith(
      'https://gateway.example/api/v1/users/profiles/nico/avatar',
      expect.anything(),
    );
    expect(members[0]).toMatchObject({
      id: fullProfile.profileId,
      name: fullProfile.alias,
      photo: null,
      color: '#5865F2',
      state,
      statusText: 'Deployando',
    });
  });

  it('listServerMembers traduce el 404 a ServerNotFoundError', async () => {
    const {repository} = setupByPath({
      '/api/v1/servers/dv/members': [404, {error: 'no existe'}],
    });

    await expect(repository.listServerMembers('dv')).rejects.toBeInstanceOf(
      ServerNotFoundError,
    );
  });

  it('listServerMembers devuelve [] sin consultar user-service cuando no hay miembros', async () => {
    const {repository, fetchFn} = setup(200, []);

    await expect(repository.listServerMembers('dv')).resolves.toEqual([]);
    expect(fetchFn).toHaveBeenCalledTimes(1);
  });

  it('no consulta el perfil propio como miembro y evita recibir su email privado', async () => {
    const ownMember = {
      userId: 'user-1',
      username: 'mateo',
      joinedAt: '2026-09-23T17:03:20Z',
      roles: ['@everyone'],
    };
    const fetchFn = jest.fn().mockResolvedValue({
      ok: true,
      status: 200,
      text: async () => JSON.stringify([ownMember]),
    });
    const client = new ApiClient({
      baseUrl: 'https://gateway.example',
      tokenStore: {
        getAccessToken: () => 'token',
        getRefreshToken: async () => null,
        setTokens: async () => {},
        clear: async () => {},
      },
      fetchFn,
    });
    const repository = new HttpServerRepository(
      client,
      buildFallback(),
      'mateo',
    );

    const members = await repository.listServerMembers('dv', {
      profileId: 'profile-mateo',
      username: 'mateo',
      alias: 'Mateo',
      email: 'private@example.com',
      description: 'Hola',
      photo: '',
      fallbackColor: '#123456',
      createdAt: '2026-01-01',
      statusText: '',
      state: 'idle',
    });

    expect(fetchFn).toHaveBeenCalledTimes(1);
    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/members',
      expect.anything(),
    );
    expect(members[0]).toMatchObject({
      name: 'Mateo',
      initials: 'M',
      color: '#123456',
      state: 'idle',
    });
    expect(members[0]).not.toHaveProperty('email');
  });

  it('listServerMembers usa fallback si user-service falla', async () => {
    const member = {
      userId: '01a0c66e-8d20-759c-884b-3498c74c1829',
      username: 'nico',
      joinedAt: '2026-09-23T17:03:20.293253Z',
      roles: ['@everyone'],
    };

    const fetchFn = jest
      .fn()
      .mockResolvedValueOnce({
        ok: true,
        status: 200,
        text: async () => JSON.stringify([member]),
      })
      .mockResolvedValueOnce({
        ok: false,
        status: 500,
        text: async () => JSON.stringify({error: 'internal error'}),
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
    const repository = new HttpServerRepository(client, buildFallback());

    const members = await repository.listServerMembers('dv');

    expect(fetchFn).toHaveBeenCalledTimes(2);
    expect(members).toEqual([
      {
        id: member.username, // fallback to username when user-service fails
        name: 'nico',
        initials: 'N',
        color: '#5865F2',
        username: 'nico',
        photo: null,
        // Sin perfil no hay estado conocido: queda `hidden`.
        state: 'hidden',
        description: undefined,
        createdAt: undefined,
        statusText: '',
        joinedAt: member.joinedAt,
        roles: member.roles,
      },
    ]);
  });

  it('kickMember hace DELETE a /members/{username} sin cuerpo', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.kickMember('dv', 'nico')).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/members/nico',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('leaveServer hace DELETE a /members/me sin cuerpo', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.leaveServer('dv')).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/members/me',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('leaveServer traduce el 409 a que el propietario no puede salir', async () => {
    const {repository} = setup(409, {error: 'owner'});

    await expect(repository.leaveServer('dv')).rejects.toMatchObject({
      name: 'LeaveServerError',
      reason: 'owner',
    });
  });

  it('leaveServer traduce el 404 a que ya no es miembro', async () => {
    const {repository} = setup(404, {error: 'no es miembro'});

    await expect(repository.leaveServer('dv')).rejects.toMatchObject({
      name: 'LeaveServerError',
      reason: 'notMember',
    });
  });

  it('leaveServer propaga los demás errores como ApiError', async () => {
    const {repository} = setup(500, {error: 'boom'});

    await expect(repository.leaveServer('dv')).rejects.toBeInstanceOf(ApiError);
  });

  it('banMember hace POST a /bans con el username en el body', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.banMember('dv', 'nico')).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/bans',
      {
        method: 'POST',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({username: 'nico'}),
      },
    );
  });

  it('unbanMember hace DELETE a /bans/{username}', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(repository.unbanMember('dv', 'nico')).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/bans/nico',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('kickMember traduce el 403 al mensaje de permisos', async () => {
    const {repository} = setup(403, {error: 'no permitido'});

    await expect(repository.kickMember('dv', 'nico')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'No tenés permiso para expulsar miembros de este servidor.',
    });
  });

  it('kickMember traduce el 409 a la protección del propietario', async () => {
    const {repository} = setup(409, {error: 'owner'});

    await expect(repository.kickMember('dv', 'dueno')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'El propietario del servidor no puede ser expulsado.',
    });
  });

  it('kickMember traduce el 403 de jerarquía al mensaje propio, no al de permisos', async () => {
    // Comparte 403 con la falta de permiso: lo que los separa es el `type` del ProblemDetail.
    const {repository} = setup(403, {
      type: MEMBER_HIERARCHY_VIOLATION_TYPE,
      detail:
        'Cannot moderate a member with an equal or higher role in the hierarchy',
    });

    await expect(repository.kickMember('dv', 'jefe')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message:
        'No podés expulsar a alguien con un rol igual o superior al tuyo.',
    });
  });

  it('banMember traduce el 403 de jerarquía al mensaje propio, no al de permisos', async () => {
    const {repository} = setup(403, {
      type: MEMBER_HIERARCHY_VIOLATION_TYPE,
      detail:
        'Cannot moderate a member with an equal or higher role in the hierarchy',
    });

    await expect(repository.banMember('dv', 'jefe')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'No podés banear a alguien con un rol igual o superior al tuyo.',
    });
  });

  it('un 403 con otro type sigue siendo el mensaje de permisos', async () => {
    const {repository} = setup(403, {
      type: 'about:blank',
      error: 'no permitido',
    });

    await expect(repository.banMember('dv', 'nico')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'No tenés permiso para banear usuarios en este servidor.',
    });
  });

  it('banMember traduce el 404 (no es miembro) al mensaje propio', async () => {
    const {repository} = setup(404, {error: 'no es miembro'});

    await expect(repository.banMember('dv', 'otro')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'Ese usuario no es miembro del servidor.',
    });
  });

  it('banMember traduce el 409 al mensaje de ban duplicado', async () => {
    const {repository} = setup(409, {error: 'ya baneado'});

    await expect(repository.banMember('dv', 'nico')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'Ese usuario ya está baneado o es el propietario del servidor.',
    });
  });

  it('unbanMember traduce el 404 al mensaje de "no está baneado"', async () => {
    const {repository} = setup(404, {error: 'sin ban'});

    await expect(repository.unbanMember('dv', 'nico')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'Ese usuario no está baneado en este servidor.',
    });
  });

  it('listBans hace GET a /bans y mapea username, autor y fecha', async () => {
    const {repository, fetchFn} = setup(200, [
      {
        serverId: 'dv',
        username: 'nico',
        bannedBy: 'mateo',
        bannedAt: '2026-10-06T12:00:00Z',
      },
    ]);

    await expect(repository.listBans('dv')).resolves.toEqual([
      {username: 'nico', bannedBy: 'mateo', bannedAt: '2026-10-06T12:00:00Z'},
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/bans',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('listBans devuelve [] cuando el servidor no tiene bans', async () => {
    const {repository} = setup(200, []);

    await expect(repository.listBans('dv')).resolves.toEqual([]);
  });

  it('listBans traduce el 403 al mensaje de permisos', async () => {
    const {repository} = setup(403, {error: 'no permitido'});

    await expect(repository.listBans('dv')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'No tenés permiso para ver los baneos de este servidor.',
    });
  });

  it('listBans traduce el 404 a "no existe el servidor"', async () => {
    const {repository} = setup(404, {error: 'no existe'});

    await expect(repository.listBans('dv')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message: 'No existe ese servidor.',
    });
  });

  it('listBans propaga los estados sin mensaje propio como ApiError', async () => {
    const {repository} = setup(500, {error: 'boom'});

    await expect(repository.listBans('dv')).rejects.toBeInstanceOf(ApiError);
  });

  it('banMember propaga los estados sin mensaje propio como ApiError', async () => {
    const {repository} = setup(500, {error: 'boom'});

    await expect(repository.banMember('dv', 'nico')).rejects.toBeInstanceOf(
      ApiError,
    );
  });

  it('muteMember hace POST a /mutes con username y duración', async () => {
    const {repository, fetchFn} = setup(200, {
      serverId: 'dv',
      username: 'nico',
      mutedBy: 'mateo',
      mutedAt: '2026-10-06T12:00:00Z',
      mutedUntil: '2026-10-06T12:10:00Z',
    });

    await expect(repository.muteMember('dv', 'nico', 600)).resolves.toEqual({
      username: 'nico',
      mutedBy: 'mateo',
      mutedAt: '2026-10-06T12:00:00Z',
      mutedUntil: '2026-10-06T12:10:00Z',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/mutes',
      {
        method: 'POST',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({username: 'nico', durationSeconds: 600}),
      },
    );
  });

  it('unmuteMember hace DELETE a /mutes/{username}', async () => {
    const {repository, fetchFn} = setup(204, null);

    await expect(
      repository.unmuteMember('dv', 'nico'),
    ).resolves.toBeUndefined();

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/mutes/nico',
      {
        method: 'DELETE',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('listMutedMembers hace GET a /mutes y mapea username, autor y vencimiento', async () => {
    const {repository, fetchFn} = setup(200, [
      {
        serverId: 'dv',
        username: 'nico',
        mutedBy: 'mateo',
        mutedAt: '2026-10-06T12:00:00Z',
        mutedUntil: '2026-10-06T12:10:00Z',
      },
    ]);

    await expect(repository.listMutedMembers('dv')).resolves.toEqual([
      {
        username: 'nico',
        mutedBy: 'mateo',
        mutedAt: '2026-10-06T12:00:00Z',
        mutedUntil: '2026-10-06T12:10:00Z',
      },
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/mutes',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('getBlockedWords hace GET a /blocked-words y devuelve la lista', async () => {
    const {repository, fetchFn} = setup(200, {words: ['insulto', 'spam']});

    await expect(repository.getBlockedWords('dv')).resolves.toEqual([
      'insulto',
      'spam',
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/blocked-words',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('updateBlockedWords hace PUT a /blocked-words con la lista completa', async () => {
    const {repository, fetchFn} = setup(200, {words: ['spam']});

    await expect(
      repository.updateBlockedWords('dv', ['spam']),
    ).resolves.toEqual(['spam']);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/blocked-words',
      {
        method: 'PUT',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({words: ['spam']}),
      },
    );
  });

  const resolveWithDeleteAndMute = {
    status: 'resolved' as const,
    deleteMessage: true,
    channelId: 'c1',
    messageId: 'm1',
    targetUsername: 'nico',
    muteUser: true,
    muteDurationSeconds: 3600,
  };

  it('resolveReportWithActions traduce el 502 a borrado no confirmado y reporte pendiente', async () => {
    const {repository} = setup(502, {
      detail: 'Messaging Service did not confirm the message deletion',
    });

    await expect(
      repository.resolveReportWithActions('dv', 7, resolveWithDeleteAndMute),
    ).rejects.toMatchObject({
      name: 'MemberModerationError',
      message:
        'No se pudo borrar el mensaje y no se aplicó ninguna acción. El reporte sigue pendiente; intentá de nuevo.',
    });
  });

  it('resolveReportWithActions traduce el 403 de jerarquía al mensaje propio', async () => {
    const {repository} = setup(403, {
      type: MEMBER_HIERARCHY_VIOLATION_TYPE,
      detail:
        'Cannot moderate a member with an equal or higher role in the hierarchy',
    });

    await expect(
      repository.resolveReportWithActions('dv', 7, resolveWithDeleteAndMute),
    ).rejects.toMatchObject({
      name: 'MemberModerationError',
      message:
        'No podés sancionar a alguien con un rol igual o superior al tuyo. El reporte sigue pendiente.',
    });
  });

  it('resolveReportWithActions traduce el 403 sin jerarquía a falta de permiso', async () => {
    const {repository} = setup(403, {
      detail: 'lacks the mute_members permission',
    });

    await expect(
      repository.resolveReportWithActions('dv', 7, resolveWithDeleteAndMute),
    ).rejects.toMatchObject({
      name: 'MemberModerationError',
      message:
        'No tenés permiso para resolver reportes o para aplicar la sanción elegida en este servidor.',
    });
  });

  it('listAuditLog hace GET a /audit-log y mapea actor, accion, target y fecha', async () => {
    const {repository, fetchFn} = setup(200, [
      {
        entryId: 3,
        action: 'mute',
        actor: 'mateo',
        target: 'nico',
        roleName: null,
        createdAt: '2026-10-06T12:00:00Z',
      },
    ]);

    await expect(repository.listAuditLog('dv')).resolves.toEqual([
      {
        id: 3,
        action: 'mute',
        actor: 'mateo',
        target: 'nico',
        roleName: null,
        createdAt: '2026-10-06T12:00:00Z',
        reason: null,
        reportId: null,
        channelId: null,
        categoryId: null,
        messageId: null,
        oldName: null,
        newName: null,
        oldDescription: null,
        newDescription: null,
        oldDefaultRoleId: null,
        newDefaultRoleId: null,
        wordsCount: null,
        reportStatus: null,
        actionsTaken: null,
        targetUsername: null,
      },
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/audit-log',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('listAuditLog pasa el cursor y el limite como query params', async () => {
    const {repository, fetchFn} = setup(200, []);

    await repository.listAuditLog('dv', {
      before: 1794606187252000000,
      limit: 50,
    });

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/audit-log?before=1794606187252000000&limit=50',
      expect.objectContaining({method: 'GET'}),
    );
  });

  it('listAuditLog traduce el 503 a registro no disponible', async () => {
    const {repository} = setup(503, {
      detail: 'Audit log is temporarily unavailable',
    });

    await expect(repository.listAuditLog('dv')).rejects.toMatchObject({
      name: 'MemberModerationError',
      message:
        'El registro de auditoría no está disponible en este momento. Intentá de nuevo más tarde.',
    });
  });

  it('listAuditLog mapea acciones de rol sin miembro objetivo', async () => {
    const {repository} = setup(200, [
      {
        entryId: 4,
        action: 'role_created',
        actor: 'mateo',
        target: null,
        roleName: 'Moderador',
        createdAt: '2026-10-06T12:05:00Z',
      },
    ]);

    await expect(repository.listAuditLog('dv')).resolves.toEqual([
      {
        id: 4,
        action: 'role_created',
        actor: 'mateo',
        target: null,
        roleName: 'Moderador',
        createdAt: '2026-10-06T12:05:00Z',
        reason: null,
        reportId: null,
        channelId: null,
        categoryId: null,
        messageId: null,
        oldName: null,
        newName: null,
        oldDescription: null,
        newDescription: null,
        oldDefaultRoleId: null,
        newDefaultRoleId: null,
        wordsCount: null,
        reportStatus: null,
        actionsTaken: null,
        targetUsername: null,
      },
    ]);
  });

  it('listAuditLog mapea los campos de acciones de canal y servidor', async () => {
    const {repository} = setup(200, [
      {
        entryId: 5,
        action: 'channel_created',
        actor: 'mateo',
        target: 'general',
        roleName: null,
        createdAt: '2026-10-06T12:10:00Z',
        channelId: '00000000-0000-0000-0000-000000000702',
      },
      {
        entryId: 6,
        action: 'server_updated',
        actor: 'mateo',
        target: null,
        roleName: null,
        createdAt: '2026-10-06T12:15:00Z',
        oldName: 'Viejo',
        newName: 'Nuevo',
        oldDescription: null,
        newDescription: 'Nueva',
        oldDefaultRoleId: 1,
        newDefaultRoleId: 2,
      },
    ]);

    await expect(repository.listAuditLog('dv')).resolves.toEqual([
      expect.objectContaining({
        id: 5,
        action: 'channel_created',
        channelId: '00000000-0000-0000-0000-000000000702',
      }),
      expect.objectContaining({
        id: 6,
        action: 'server_updated',
        oldName: 'Viejo',
        newName: 'Nuevo',
        oldDescription: null,
        newDescription: 'Nueva',
        oldDefaultRoleId: 1,
        newDefaultRoleId: 2,
      }),
    ]);
  });

  it('createReport hace POST a /reports y mapea el reporte creado', async () => {
    const {repository, fetchFn} = setup(201, {
      reportId: 7,
      reporter: 'mateo',
      targetType: 'message',
      targetRef: 'm1',
      reason: 'Spam',
      context: 'nico: spam',
      status: 'pending',
      createdAt: '2026-10-06T12:00:00Z',
    });

    await expect(
      repository.createReport('dv', 'message', 'm1', 'Spam', 'nico: spam'),
    ).resolves.toEqual({
      id: 7,
      reporter: 'mateo',
      targetType: 'message',
      targetRef: 'm1',
      reason: 'Spam',
      context: 'nico: spam',
      status: 'pending',
      createdAt: '2026-10-06T12:00:00Z',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/reports',
      {
        method: 'POST',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({
          targetType: 'message',
          targetRef: 'm1',
          reason: 'Spam',
          context: 'nico: spam',
        }),
      },
    );
  });

  it('createReport traduce el 409 de reporte pendiente a ReportAlreadyPendingError', async () => {
    const {repository} = setup(409, {
      type: 'urn:discordia:problem:report-already-pending',
      title: 'Conflict',
      status: 409,
      detail: 'already pending',
    });

    await expect(
      repository.createReport('dv', 'message', 'm1', 'Spam'),
    ).rejects.toBeInstanceOf(ReportAlreadyPendingError);
  });

  it('listReports hace GET a /reports con el filtro de estado', async () => {
    const {repository, fetchFn} = setup(200, [
      {
        reportId: 7,
        reporter: 'mateo',
        targetType: 'user',
        targetRef: 'nico',
        reason: 'Toxic',
        context: null,
        status: 'pending',
        createdAt: '2026-10-06T12:00:00Z',
      },
    ]);

    await expect(repository.listReports('dv')).resolves.toEqual([
      {
        id: 7,
        reporter: 'mateo',
        targetType: 'user',
        targetRef: 'nico',
        reason: 'Toxic',
        context: null,
        status: 'pending',
        createdAt: '2026-10-06T12:00:00Z',
      },
    ]);

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/reports?status=pending',
      {
        method: 'GET',
        headers: {Authorization: 'Bearer test-access-token'},
        body: undefined,
      },
    );
  });

  it('resolveReport hace PATCH a /reports/{id}', async () => {
    const {repository, fetchFn} = setup(200, {
      reportId: 7,
      reporter: 'mateo',
      targetType: 'message',
      targetRef: 'm1',
      reason: 'Spam',
      context: null,
      status: 'resolved',
      createdAt: '2026-10-06T12:00:00Z',
    });

    await expect(
      repository.resolveReport('dv', 7, 'resolved'),
    ).resolves.toMatchObject({
      id: 7,
      status: 'resolved',
    });

    expect(fetchFn).toHaveBeenCalledWith(
      'https://gateway.example/api/v1/servers/dv/reports/7',
      {
        method: 'PATCH',
        headers: {
          Authorization: 'Bearer test-access-token',
          'Content-Type': 'application/json',
        },
        body: JSON.stringify({status: 'resolved'}),
      },
    );
  });

  it('delega mensajes y MDs en el fallback', async () => {
    const {repository, fallback, fetchFn} = setup(200, []);

    await repository.listDirectMessages();
    await repository.listMessages('general');

    expect(fallback.listDirectMessages).toHaveBeenCalled();
    expect(fallback.listMessages).toHaveBeenCalledWith('general');
    expect(fetchFn).not.toHaveBeenCalled();
  });

  it('delega la suscripción en vivo al repository de mensajes', () => {
    const {repository, fallback} = setup(200, []);
    const onEvent = jest.fn();

    repository.subscribeToMessages('general', onEvent);

    expect(fallback.subscribeToMessages).toHaveBeenCalledWith(
      'general',
      onEvent,
    );
  });
});

describe('toChannelCategories', () => {
  it('mantiene los canales sin categoría en la categoría predeterminada', () => {
    const categories = toChannelCategories([channel({})], []);

    expect(categories.map(c => [c.id, c.index])).toEqual([['default', 0]]);
    expect(categories[0]?.channels[0]).toMatchObject({
      id: 'c-1',
      index: 0,
    });
  });
});

describe('serverInitials', () => {
  it.each([
    ['Devs Club', 'DC'],
    ['el servidor de deepin', 'ES'],
    ['backend', 'BA'],
    ['a', 'A'],
    ['   ', '?'],
  ])('%j → %j', (name, expected) => {
    expect(serverInitials(name)).toBe(expected);
  });
});

describe('serverColor', () => {
  it('es estable para el mismo id', () => {
    expect(serverColor('abc')).toBe(serverColor('abc'));
  });
});

it('devuelve miembros desde caché aunque el refresh remoto siga pendiente', async () => {
  const publicProfiles = {
    getCachedProfile: jest.fn().mockResolvedValue(null),
    refreshSummaries: jest.fn().mockReturnValue(new Promise(() => {})),
    getProfileSummary: jest.fn(),
  } as unknown as PublicProfileRepository;
  const fetchFn = jest.fn().mockResolvedValue({
    ok: true,
    status: 200,
    text: async () =>
      JSON.stringify([
        {username: 'ana', roles: ['@everyone'], joinedAt: '2026-01-01'},
      ]),
  });
  const client = new ApiClient({
    baseUrl: 'https://gateway.example',
    fetchFn,
    tokenStore: {
      getAccessToken: () => 'synthetic',
      getRefreshToken: async () => null,
      setTokens: async () => {},
      clear: async () => {},
    },
  });
  const repository = new HttpServerRepository(
    client,
    buildFallback(),
    'mateo',
    publicProfiles,
  );
  await expect(repository.listServerMembers('server')).resolves.toEqual([
    expect.objectContaining({username: 'ana', photo: null}),
  ]);
  expect(publicProfiles.refreshSummaries).toHaveBeenCalledWith(['ana']);
  expect(publicProfiles.getProfileSummary).not.toHaveBeenCalled();
});

describe('caché independiente de pertenencia', () => {
  const roster = [{username: 'ana', roles: ['Admin'], joinedAt: '2026-01-01'}];
  const build = () => {
    const request = jest.fn().mockResolvedValue(roster);
    const cache = {
      get: jest.fn().mockResolvedValue(roster),
      save: jest.fn().mockResolvedValue(undefined),
      remove: jest.fn().mockResolvedValue(undefined),
      removeMember: jest.fn().mockResolvedValue(undefined),
    };
    const publicProfiles = {
      getCachedProfile: jest.fn().mockResolvedValue(null),
      refreshSummaries: jest.fn().mockResolvedValue(undefined),
    } as unknown as PublicProfileRepository;
    return {
      request,
      cache,
      publicProfiles,
      repository: new HttpServerRepository(
        {request} as unknown as ApiClient,
        buildFallback(),
        'mateo',
        publicProfiles,
        cache,
      ),
    };
  };

  it('muestra identidades cacheadas sin HTTP ni refrescos y agenda perfiles después de confirmar la lista real', async () => {
    const {repository, request, cache, publicProfiles} = build();
    expect(await repository.getCachedServerMembers('dv')).toEqual([
      expect.objectContaining({
        username: 'ana',
        roles: ['Admin'],
        profileStatus: 'loading',
      }),
    ]);
    expect(request).not.toHaveBeenCalled();
    expect(publicProfiles.refreshSummaries).not.toHaveBeenCalled();
    await repository.listServerMembers('dv');
    expect(cache.save).toHaveBeenCalledWith('dv', roster);
    expect(publicProfiles.refreshSummaries).toHaveBeenCalledWith(['ana']);
    expect(request).toHaveBeenCalledTimes(1);
  });

  it.each([403, 404])('invalida pertenencia ante HTTP %s', async status => {
    const {repository, request, cache} = build();
    request.mockRejectedValue(new ApiError(status, 'not allowed'));
    await expect(repository.listServerMembers('dv')).rejects.toBeInstanceOf(
      status === 403 ? ServerAccessDeniedError : ServerNotFoundError,
    );
    expect(cache.remove).toHaveBeenCalledWith('dv');
  });

  it('conserva la caché ante errores técnicos y el fallo de almacenamiento no impide usar la red', async () => {
    const {repository, request, cache} = build();
    request.mockRejectedValueOnce(new Error('offline'));
    await expect(repository.listServerMembers('dv')).rejects.toThrow('offline');
    expect(cache.remove).not.toHaveBeenCalled();
    cache.save.mockRejectedValueOnce(new Error('quota'));
    await expect(repository.listServerMembers('dv')).resolves.toHaveLength(1);
  });

  it('actualiza la pertenencia local tras moderar o abandonar el servidor', async () => {
    const {repository, cache} = build();
    await repository.kickMember('dv', 'ana');
    await repository.banMember('dv', 'bea');
    expect(cache.removeMember.mock.calls).toEqual([
      ['dv', 'ana'],
      ['dv', 'bea'],
    ]);
    await repository.leaveServer('dv');
    expect(cache.remove).toHaveBeenCalledWith('dv');
    cache.remove.mockClear();
    await repository.deleteServer('dv');
    expect(cache.remove).toHaveBeenCalledWith('dv');
  });
});

it('does not equate denial of the members endpoint with removal from the server list', async () => {
  const request = jest.fn().mockRejectedValue(new ApiError(403, 'not allowed'));
  const listCache = {
    remove: jest.fn().mockResolvedValue(undefined),
  } as unknown as ServerListCacheAccess;
  const repository = new HttpServerRepository(
    {request} as unknown as ApiClient,
    buildFallback(),
    'me',
    null,
    null,
    null,
    listCache,
  );
  await expect(repository.listServerMembers('s1')).rejects.toBeInstanceOf(
    ServerAccessDeniedError,
  );
  expect(listCache.remove).not.toHaveBeenCalled();
});

it.each([403, 404])(
  'translates server-list access failure %i for cache invalidation',
  async status => {
    const request = jest
      .fn()
      .mockRejectedValue(new ApiError(status, 'not allowed'));
    const repository = new HttpServerRepository(
      {request} as unknown as ApiClient,
      buildFallback(),
    );
    await expect(repository.listServers()).rejects.toBeInstanceOf(
      status === 403 ? ServerAccessDeniedError : ServerNotFoundError,
    );
  },
);
