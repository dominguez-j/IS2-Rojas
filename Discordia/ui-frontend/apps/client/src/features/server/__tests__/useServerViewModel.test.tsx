import {ServerListCache} from '../data/ServerListCache';
import {ServerChannelsCache} from '../data/ServerChannelsCache';
import type {SnapshotStorage} from '../../../shared/cache/SnapshotStorage';
import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {
  ChatMessage,
  ServerDetail,
  ServerMember,
  ServerSummary,
} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import type {Role} from '../../roles/model/RoleModel';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import {ServerNotFoundError} from '../model/ServerErrors';
import {useServerViewModel} from '../viewmodel/useServerViewModel';

const servers: ServerSummary[] = [
  {
    id: 'dv',
    name: 'Devs Club',
    label: 'DV',
    color: '#3B82F6',
    ownerUsername: 'mateo',
  },
];

const detail: ServerDetail = {
  id: 'dv',
  label: 'DV',
  color: '#3B82F6',
  ownerUsername: 'mateo',
  name: 'Devs Club',
  myPermissions: [],
  categories: [
    {
      id: 'general',
      title: 'General',
      index: 0,
      channels: [
        {id: 'bienvenida', name: 'bienvenida', kind: 'announcement', index: 0},
      ],
    },
  ],
};

const initialMessages: ChatMessage[] = [
  {
    id: 'm1',
    authorId: 'nico',
    authorName: 'Nico Salas',
    authorInitials: 'NS',
    authorColor: '#10B981',
    text: 'Hola',
    time: 'Hoy a las 10:23',
  },
];

const layoutDetail: ServerDetail = {
  ...detail,
  categories: [
    ...detail.categories,
    {
      id: 'voice',
      title: 'Voz',
      index: 1,
      channels: [{id: 'voz-general', name: 'general', kind: 'voice', index: 0}],
    },
    {id: 'events', title: 'Eventos', index: 2, channels: []},
  ],
};

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return {promise, resolve, reject};
}

const members: ServerMember[] = [
  {
    id: 'juli',
    name: 'Juli Gómez',
    initials: 'JG',
    color: '#3B82F6',
    state: 'hidden',
    roles: ['@everyone', 'Devs'],
  },
  {
    id: 'nico',
    name: 'Nico Salas',
    initials: 'NS',
    color: '#10B981',
    state: 'online',
    roles: ['@everyone', 'Devs'],
  },
  {
    id: 'mica',
    name: 'Mica Fernández',
    initials: 'MF',
    color: '#8B5CF6',
    state: 'idle',
    roles: ['@everyone'],
  },
];

const roles: Role[] = [
  {
    roleId: 1,
    name: '@everyone',
    color: '#99AAB5',
    position: 0,
    permissions: [],
  },
  {roleId: 2, name: 'Devs', color: '#3B82F6', position: 1, permissions: []},
];

function buildRoleRepository(): RoleRepository {
  return {
    listRoles: jest.fn().mockResolvedValue(roles),
    createRole: jest.fn(),
    updateRole: jest.fn(),
    deleteRole: jest.fn(),
    listMembers: jest.fn().mockResolvedValue([]),
    assignRole: jest.fn(),
    removeRole: jest.fn(),
  };
}

const roleRepository = buildRoleRepository();

function buildRepository(): ServerRepository {
  return {
    listServers: jest.fn().mockResolvedValue(servers),
    getServerDetail: jest.fn().mockResolvedValue(detail),
    updateServer: jest.fn().mockResolvedValue({
      id: 'dv',
      name: 'Devs Club',
      label: 'DV',
      color: '#3B82F6',
    }),
    moveChannelToCategory: jest.fn().mockResolvedValue(undefined),
    reorderCategory: jest.fn().mockResolvedValue(undefined),
    deleteServer: jest.fn().mockResolvedValue(undefined),
    deleteCategory: jest.fn().mockResolvedValue(undefined),
    updateCategory: jest
      .fn()
      .mockImplementation((categoryId, input) =>
        Promise.resolve({id: categoryId, name: input.name ?? ''}),
      ),
    listServerMembers: jest.fn().mockResolvedValue(members),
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
      items: initialMessages,
      nextBefore: null,
      nextAfter: 1,
    }),
    searchMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendMessage: jest.fn().mockImplementation((_channelId, text) =>
      Promise.resolve({
        id: 'm2',
        authorId: 'aaa',
        authorName: 'aaa',
        authorInitials: 'AA',
        authorColor: '#2DD4A8',
        text,
        time: 'Ahora',
      }),
    ),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    editMessage: jest.fn().mockResolvedValue(undefined),
    deleteMessage: jest.fn().mockResolvedValue(undefined),
    toggleReaction: jest.fn().mockResolvedValue(undefined),
    listDirectMessages: jest.fn().mockResolvedValue([]),
  };
}

describe('useServerViewModel', () => {
  it('arranca en modo home y carga los servidores', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    expect(result.current.mode).toBe('home');
    await waitFor(() => expect(result.current.servers).toHaveLength(1));
  });

  it('deduplica la carga concurrente de servidores para el mismo repository', async () => {
    const repository = buildRepository();
    let resolveServers!: (list: ServerSummary[]) => void;
    (repository.listServers as jest.Mock).mockImplementation(
      () =>
        new Promise(resolve => {
          resolveServers = resolve;
        }),
    );
    const first = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    const second = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    expect(repository.listServers).toHaveBeenCalledTimes(1);
    await act(async () => {
      resolveServers(servers);
    });
    await waitFor(() => expect(first.result.current.servers).toHaveLength(1));
    await waitFor(() => expect(second.result.current.servers).toHaveLength(1));

    const third = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    expect(repository.listServers).toHaveBeenCalledTimes(2);
    await act(async () => {
      resolveServers(servers);
    });
    await waitFor(() => expect(third.result.current.servers).toHaveLength(1));
  });

  it('ignora servidores de un repository reemplazado mientras se cargaba', async () => {
    const oldRepository = buildRepository();
    const currentRepository = buildRepository();
    const oldServers = [{...servers[0]!, id: 'old', name: 'Old'}];
    let resolveOldServers!: (list: ServerSummary[]) => void;
    (oldRepository.listServers as jest.Mock).mockImplementation(
      () =>
        new Promise(resolve => {
          resolveOldServers = resolve;
        }),
    );
    let activeRepository = oldRepository;
    const {result, rerender} = await renderHook(() =>
      useServerViewModel(activeRepository, roleRepository),
    );

    await act(async () => {
      await Promise.resolve();
    });
    activeRepository = currentRepository;
    await rerender(undefined);
    await waitFor(() => expect(result.current.servers).toEqual(servers));
    await act(async () => {
      resolveOldServers(oldServers);
      await Promise.resolve();
    });

    expect(result.current.servers).toEqual(servers);
  });

  it('selectServer cambia a modo server y carga el canal y sus mensajes', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });

    expect(result.current.mode).toBe('server');
    await waitFor(() =>
      expect(result.current.activeChannel?.id).toBe('bienvenida'),
    );
  });

  it('selectServerChannel abre un canal puntual de otro servidor en vez del primero', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockResolvedValue(layoutDetail);
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServerChannel('dv', 'voz-general');
    });

    expect(result.current.mode).toBe('server');
    await waitFor(() =>
      expect(result.current.activeChannel?.id).toBe('voz-general'),
    );
  });

  it('selectServerChannel desde el inicio vuelve al canal del servidor ya activo', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockResolvedValue(layoutDetail);
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.activeChannel?.id).toBe('bienvenida'),
    );
    await act(async () => {
      result.current.selectHome();
    });

    await act(async () => {
      result.current.selectServerChannel('dv', 'voz-general');
    });

    expect(result.current.mode).toBe('server');
    expect(result.current.activeChannel?.id).toBe('voz-general');
  });

  it('removeServer saca el servidor activo de la barra y vuelve al inicio', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    await waitFor(() => expect(result.current.servers).toHaveLength(1));

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() => expect(result.current.serverDetail?.id).toBe('dv'));

    await act(async () => {
      result.current.removeServer('dv');
    });

    expect(result.current.servers).toEqual([]);
    expect(result.current.mode).toBe('home');
    expect(result.current.activeServerId).toBeNull();
    expect(result.current.serverDetail).toBeNull();
  });

  it('saca el servidor y vuelve al inicio si el detalle responde 404', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockRejectedValue(
      new ServerNotFoundError(),
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    await waitFor(() => expect(result.current.servers).toHaveLength(1));

    await act(async () => {
      result.current.selectServer('dv');
    });

    await waitFor(() => expect(result.current.mode).toBe('home'));
    expect(result.current.servers).toEqual([]);
    expect(result.current.activeServerId).toBeNull();
    expect(result.current.serverDetail).toBeNull();
    expect(result.current.error).toBeNull();
  });

  it('removeServer de otro servidor no cambia la navegación', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );
    await waitFor(() => expect(result.current.servers).toHaveLength(1));

    await act(async () => {
      result.current.selectServer('dv');
    });

    await act(async () => {
      result.current.removeServer('otro');
    });

    expect(result.current.servers).toHaveLength(1);
    expect(result.current.mode).toBe('server');
    expect(result.current.activeServerId).toBe('dv');
  });

  it('vuelve a cargar el mismo servidor al regresar del formulario de categoría', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() => expect(result.current.serverDetail?.id).toBe('dv'));

    const refreshedDetail: ServerDetail = {
      ...detail,
      categories: [
        ...detail.categories,
        {id: 'local-1', title: 'Comunidad', index: 1, channels: []},
      ],
    };
    (repository.getServerDetail as jest.Mock).mockResolvedValue(
      refreshedDetail,
    );

    await act(async () => {
      result.current.selectServer('dv');
    });

    await waitFor(() =>
      expect(result.current.serverDetail?.categories[1]?.title).toBe(
        'Comunidad',
      ),
    );
    expect(repository.getServerDetail).toHaveBeenCalledTimes(2);
  });

  it('actualiza los canales del servidor al refrescar sus datos', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories[0]?.channels).toHaveLength(
        1,
      ),
    );

    const updatedDetail = {
      ...detail,
      categories: [
        ...detail.categories,
        {
          id: 'new-category',
          title: 'Otros',
          index: 1,
          channels: [
            {id: 'nuevo', name: 'nuevo', kind: 'text' as const, index: 0},
          ],
        },
      ],
    };
    (repository.getServerDetail as jest.Mock).mockResolvedValue(updatedDetail);

    await act(async () => {
      await result.current.refreshServerDetail();
    });

    expect(result.current.serverDetail?.categories).toEqual(
      updatedDetail.categories,
    );
    expect(result.current.activeChannel?.id).toBe('bienvenida');
    expect(repository.getServerDetail).toHaveBeenCalledTimes(2);
  });

  it('mantiene el detalle más reciente cuando termina tarde la carga inicial', async () => {
    const repository = buildRepository();
    let resolveInitial: ((detail: ServerDetail) => void) | undefined;
    const lateInitialDetail = new Promise<ServerDetail>(resolve => {
      resolveInitial = resolve;
    });
    const refreshedDetail: ServerDetail = {
      ...detail,
      categories: [
        ...detail.categories,
        {id: 'created-category', title: 'Comunidad', index: 1, channels: []},
      ],
    };
    (repository.getServerDetail as jest.Mock)
      .mockReturnValueOnce(lateInitialDetail)
      .mockResolvedValueOnce(refreshedDetail);
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(repository.getServerDetail).toHaveBeenCalledTimes(1),
    );

    await act(async () => {
      await result.current.refreshServerDetail();
    });
    expect(result.current.serverDetail?.categories[1]?.title).toBe('Comunidad');

    await act(async () => {
      resolveInitial?.(detail);
      await lateInitialDetail;
    });
    expect(result.current.serverDetail?.categories[1]?.title).toBe('Comunidad');
  });

  it('persiste mover canales y reordenar categorías en el back', async () => {
    const repository = buildRepository();
    const detailWithCategories: ServerDetail = {
      ...detail,
      categories: [
        ...detail.categories,
        {id: 'voice', title: 'Voz', index: 1, channels: []},
        {id: 'events', title: 'Eventos', index: 2, channels: []},
      ],
    };
    (repository.getServerDetail as jest.Mock).mockResolvedValue(
      detailWithCategories,
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories).toHaveLength(3),
    );

    await act(async () => {
      await result.current.moveChannel('bienvenida', 'voice');
    });
    expect(repository.moveChannelToCategory).toHaveBeenCalledWith(
      'bienvenida',
      'voice',
      0,
    );
    expect(result.current.serverDetail?.categories[0]?.channels).toEqual([]);
    expect(result.current.serverDetail?.categories[1]?.channels[0]?.id).toBe(
      'bienvenida',
    );
    expect(result.current.serverDetail?.categories[1]?.channels[0]?.index).toBe(
      0,
    );

    await act(async () => {
      await result.current.moveCategory('events', 'general', 'before');
    });
    expect(repository.reorderCategory).toHaveBeenCalledWith('events', 0);
    expect(
      result.current.serverDetail?.categories.map(({id, index}) => [id, index]),
    ).toEqual([
      ['events', 0],
      ['general', 1],
      ['voice', 2],
    ]);
  });

  it('aplica el movimiento de canal antes de que responda el back y lo conserva', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockResolvedValue(layoutDetail);
    const pending = deferred<void>();
    (repository.moveChannelToCategory as jest.Mock).mockReturnValue(
      pending.promise,
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories).toHaveLength(3),
    );

    let moving!: Promise<void>;
    await act(async () => {
      moving = result.current.moveChannel('bienvenida', 'voice');
    });

    // El layout optimista ya está aplicado aunque el back no respondió.
    expect(result.current.serverDetail?.categories[0]?.channels).toEqual([]);
    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['voz-general', 'bienvenida']);

    await act(async () => {
      pending.resolve();
      await moving;
    });

    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['voz-general', 'bienvenida']);
  });

  it('revierte el movimiento de canal si el back falla', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockResolvedValue(layoutDetail);
    const pending = deferred<void>();
    (repository.moveChannelToCategory as jest.Mock).mockReturnValue(
      pending.promise,
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories).toHaveLength(3),
    );

    let moving!: Promise<void>;
    await act(async () => {
      moving = result.current.moveChannel('bienvenida', 'voice');
    });

    await act(async () => {
      pending.reject(new Error('boom'));
      await moving;
    });

    expect(result.current.serverDetail?.categories[0]?.channels[0]?.id).toBe(
      'bienvenida',
    );
    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['voz-general']);
    expect(result.current.error).toBe('No se pudo mover el canal');
    // Al revertir no hace falta reconciliar con el servidor.
    expect(repository.getServerDetail).toHaveBeenCalledTimes(1);
  });

  it('aplica el reordenamiento de categorías antes del back y lo revierte si falla', async () => {
    const repository = buildRepository();
    (repository.getServerDetail as jest.Mock).mockResolvedValue(layoutDetail);
    const pending = deferred<void>();
    (repository.reorderCategory as jest.Mock).mockReturnValue(pending.promise);
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories).toHaveLength(3),
    );

    let moving!: Promise<void>;
    await act(async () => {
      moving = result.current.moveCategory('events', 'general', 'before');
    });

    expect(
      result.current.serverDetail?.categories.map(({id, index}) => [id, index]),
    ).toEqual([
      ['events', 0],
      ['general', 1],
      ['voice', 2],
    ]);

    await act(async () => {
      pending.reject(new Error('boom'));
      await moving;
    });

    expect(
      result.current.serverDetail?.categories.map(({id, index}) => [id, index]),
    ).toEqual([
      ['general', 0],
      ['voice', 1],
      ['events', 2],
    ]);
    expect(result.current.error).toBe('No se pudo reordenar la categoría');
  });

  it('no pisa un segundo movimiento si el primero falla', async () => {
    const repository = buildRepository();
    const refresh = deferred<ServerDetail>();
    (repository.getServerDetail as jest.Mock)
      .mockResolvedValueOnce(layoutDetail)
      .mockImplementationOnce(() => refresh.promise);
    const firstMove = deferred<void>();
    const secondMove = deferred<void>();
    (repository.moveChannelToCategory as jest.Mock)
      .mockReturnValueOnce(firstMove.promise)
      .mockReturnValueOnce(secondMove.promise);
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });
    await waitFor(() =>
      expect(result.current.serverDetail?.categories).toHaveLength(3),
    );

    let movingFirst!: Promise<void>;
    await act(async () => {
      movingFirst = result.current.moveChannel('bienvenida', 'voice');
    });
    let movingSecond!: Promise<void>;
    await act(async () => {
      movingSecond = result.current.moveChannel('voz-general', 'events');
    });

    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['bienvenida']);
    expect(
      result.current.serverDetail?.categories[2]?.channels.map(c => c.id),
    ).toEqual(['voz-general']);

    await act(async () => {
      firstMove.reject(new Error('boom'));
      await movingFirst;
    });

    // El fallo del primero no revierte el layout del segundo.
    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['bienvenida']);
    expect(
      result.current.serverDetail?.categories[2]?.channels.map(c => c.id),
    ).toEqual(['voz-general']);
    expect(result.current.error).toBe('No se pudo mover el canal');
    // Sí reconcilia contra el servidor (queda pendiente hasta resolver).
    expect(repository.getServerDetail).toHaveBeenCalledTimes(2);

    await act(async () => {
      secondMove.resolve();
      await movingSecond;
    });

    expect(
      result.current.serverDetail?.categories[1]?.channels.map(c => c.id),
    ).toEqual(['bienvenida']);
    expect(
      result.current.serverDetail?.categories[2]?.channels.map(c => c.id),
    ).toEqual(['voz-general']);
  });

  it('selectServer carga los miembros del servidor agrupados por estado y rol', async () => {
    const repository = buildRepository();
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    expect(repository.listServerMembers).not.toHaveBeenCalled();

    await act(async () => {
      result.current.selectServer('dv');
    });

    await waitFor(() =>
      expect(result.current.memberGroups.roles).toHaveLength(1),
    );
    expect(repository.listServerMembers).toHaveBeenCalledWith('dv', undefined);
    expect(roleRepository.listRoles).toHaveBeenCalledWith('dv');
    // Mica solo tiene @everyone: cuelga de "en línea", no de una banda de rol.
    expect(result.current.memberGroups.online.map(m => m.id)).toEqual(['mica']);
    expect(result.current.memberGroups.roles.map(g => g.roleName)).toEqual([
      'Devs',
    ]);
    expect(
      result.current.memberGroups.roles[0]!.members.map(m => m.id),
    ).toEqual(['juli', 'nico']);
  });

  it('agrupa solo por estado si los roles del servidor no se pueden cargar', async () => {
    const repository = buildRepository();
    const failingRoleRepository = buildRoleRepository();
    (failingRoleRepository.listRoles as jest.Mock).mockRejectedValue(
      new Error('boom'),
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, failingRoleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });

    await waitFor(() =>
      expect(result.current.memberGroups.online).toHaveLength(3),
    );
    expect(result.current.error).toBeNull();
    expect(result.current.memberGroups.online.map(m => m.id)).toEqual([
      'juli',
      'mica',
      'nico',
    ]);
    expect(result.current.memberGroups.roles).toHaveLength(0);
  });

  it('muestra un error si no se pueden cargar los miembros', async () => {
    const repository = buildRepository();
    (repository.listServerMembers as jest.Mock).mockRejectedValue(
      new Error('boom'),
    );
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await act(async () => {
      result.current.selectServer('dv');
    });

    await waitFor(() =>
      expect(result.current.error).toBe('No se pudieron cargar los miembros'),
    );
    expect(result.current.memberGroups.online).toHaveLength(0);
    expect(result.current.memberGroups.roles).toHaveLength(0);
  });

  it('permite limpiar un error después de mostrar la notificación', async () => {
    const repository = buildRepository();
    (repository.listServers as jest.Mock).mockRejectedValue(new Error('boom'));
    const {result} = await renderHook(() =>
      useServerViewModel(repository, roleRepository),
    );

    await waitFor(() =>
      expect(result.current.error).toBe('No se pudieron cargar los servidores'),
    );

    await act(async () => {
      result.current.clearError();
    });

    expect(result.current.error).toBeNull();
  });
});

it('entra al servidor caliente sin una vista vacía y conserva el canal seleccionado fuera de la ventana', async () => {
  const entries = new Map<string, unknown>();
  const storage: SnapshotStorage = {
    get: async key => entries.get(key),
    put: async (key, value) => {
      entries.set(key, value);
    },
    remove: async key => {
      entries.delete(key);
    },
  };
  const full: ServerDetail = {
    ...detail,
    categories: [
      {
        id: 'cat',
        title: 'General',
        index: 0,
        channels: Array.from({length: 150}, (_, i) => ({
          id: 'cached-' + i,
          name: 'Canal ' + i,
          kind: 'text' as const,
          index: i,
        })),
      },
    ],
  };
  const cache = new ServerChannelsCache(storage).forAccount('mateo');
  const directory = cache.forServer('dv', async () => full);
  await directory.refresh();
  const repository = buildRepository();
  repository.channelDirectory = () => directory;
  const frames: (ServerDetail | null)[] = [];
  const {result} = await renderHook(() => {
    const vm = useServerViewModel(repository, roleRepository);
    if (vm.mode === 'server') frames.push(vm.serverDetail);
    return vm;
  });
  await act(async () => result.current.selectServer('dv'));
  expect(frames.every(frame => frame !== null)).toBe(true);
  await act(async () => result.current.selectChannel('cached-3'));
  await act(async () => {
    await directory.move('forward');
    await directory.move('forward');
  });
  expect(result.current.activeChannel?.id).toBe('cached-3');
  expect(
    result.current.serverDetail?.categories.flatMap(
      category => category.channels,
    ),
  ).toHaveLength(40);
});

it('opens a cached server while the server list refreshes and returns home on confirmed removal', async () => {
  const storageEntries = new Map<string, unknown>();
  const storage: SnapshotStorage = {
    get: async key => storageEntries.get(key),
    put: async (key, value) => {
      storageEntries.set(key, value);
    },
    remove: async key => {
      storageEntries.delete(key);
    },
  };
  const cache = new ServerListCache(storage);
  const access = cache.forAccount('me', () => {});
  await access.directory(async () => servers).refresh();
  const remote = deferred<ServerSummary[]>();
  const repository = buildRepository();
  repository.serverDirectory = () => access.directory(() => remote.promise);
  const {result} = await renderHook(() =>
    useServerViewModel(repository, roleRepository),
  );
  expect(result.current.servers).toHaveLength(1);
  await act(async () => result.current.selectServer('dv'));
  expect(result.current.mode).toBe('server');
  await waitFor(() =>
    expect(result.current.activeChannelId).toBe('bienvenida'),
  );
  await act(async () => remote.resolve([]));
  await waitFor(() => expect(result.current.mode).toBe('home'));
  expect(result.current.activeServerId).toBeNull();
  expect(result.current.activeChannelId).toBeNull();
  expect(result.current.servers).toEqual([]);
});

it('keeps an active server that exists outside the cropped server rail', async () => {
  const access = new ServerListCache({
    get: async () => null,
    put: async () => {},
    remove: async () => {},
  }).forAccount('me', () => {});
  const all = Array.from({length: 120}, (_, i) => ({
    ...servers[0]!,
    id: 's' + i,
  }));
  const repository = buildRepository();
  repository.serverDirectory = () => access.directory(async () => all);
  const {result} = await renderHook(() =>
    useServerViewModel(repository, roleRepository),
  );
  await waitFor(() => expect(result.current.servers).toHaveLength(30));
  await act(async () => result.current.selectServer('s119'));
  await waitFor(() => expect(result.current.serverDetail).not.toBeNull());
  expect(result.current.mode).toBe('server');
  expect(result.current.activeServerId).toBe('s119');
});
