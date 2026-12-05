import {act, renderHook, waitFor} from '@testing-library/react-native';

import type {ServerDetail, ServerMember} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import type {Role} from '../../roles/model/RoleModel';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {ChannelRepository} from '../model/ChannelRepository';
import {useChannelSettingsViewModel} from '../viewmodel/useChannelSettingsViewModel';

const SERVER_ID = 's1';
const CHANNEL_ID = 'c1';

const everyone: Role = {
  roleId: 1,
  name: '@everyone',
  color: '#99AAB5',
  position: 0,
  permissions: ['view_channels', 'send_messages'],
};
const moderator: Role = {
  roleId: 2,
  name: 'Moderadores',
  color: '#F2495C',
  position: 1,
  permissions: ['manage_roles'],
};
const admin: Role = {
  roleId: 3,
  name: 'Admins',
  color: '#2DD4A8',
  position: 4,
  permissions: ['manage_roles'],
};
const ownerRole: Role = {
  roleId: 4,
  name: 'Jefes',
  color: '#5B6EF5',
  position: 7,
  permissions: ['manage_roles'],
};

const serverDetail: ServerDetail = {
  id: SERVER_ID,
  name: 'Gaming',
  label: 'G',
  color: '#2DD4A8',
  ownerUsername: 'mateo',
  myPermissions: [],
  categories: [
    {
      id: 'cat1',
      title: 'General',
      index: 0,
      channels: [
        {
          id: CHANNEL_ID,
          name: 'general',
          kind: 'text',
          index: 0,
        },
      ],
    },
  ],
};

function member(username: string, roles: string[]): ServerMember {
  // `username` es con el que el backend identifica al miembro; `name` es el nombre visible.
  return {
    id: username,
    name: username,
    username,
    initials: 'X',
    color: '#fff',
    state: 'online',
    roles,
  };
}

/**
 * Monta el ViewModel con el servidor, sus roles y sus miembros ya resueltos. La fila propia es
 * la que define hasta dónde llega el usuario en la jerarquía.
 */
async function setup(currentUsername: string | null, members: ServerMember[]) {
  const serverRepository = {
    getServerDetail: jest.fn().mockResolvedValue(serverDetail),
    listServerMembers: jest.fn().mockResolvedValue(members),
  } as unknown as ServerRepository;
  const roleRepository = {
    listRoles: jest
      .fn()
      .mockResolvedValue([everyone, moderator, admin, ownerRole]),
  } as unknown as RoleRepository;
  const channelRepository = {
    getChannels: jest.fn().mockResolvedValue([]),
  } as unknown as ChannelRepository;

  const hook = await renderHook(() =>
    useChannelSettingsViewModel({
      channelId: CHANNEL_ID,
      serverId: SERVER_ID,
      channelRepository,
      serverRepository,
      roleRepository,
      onDeleted: jest.fn(),
      currentUsername,
    }),
  );
  return hook;
}

describe('useChannelSettingsViewModel · roles administrables', () => {
  it('deja fuera los roles que quedan por encima del más alto del usuario', async () => {
    // Lucia tiene Moderadores (1) y Admins (4): puede tocar el rol base y esos dos, no Jefes (7),
    // que el backend rechaza con 403 por jerarquía.
    const {result} = await setup('lucia', [
      member('lucia', ['@everyone', 'Moderadores', 'Admins']),
    ]);

    await waitFor(() => expect(result.current.isLoading).toBe(false));

    expect(result.current.roles.map(role => role.name)).toEqual([
      '@everyone',
      'Moderadores',
      'Admins',
    ]);
  });

  it('incluye el rol propio: se puede editar el rol que uno tiene asignado', async () => {
    const {result} = await setup('lucia', [
      member('lucia', ['@everyone', 'Moderadores']),
    ]);

    await waitFor(() => expect(result.current.isLoading).toBe(false));

    expect(result.current.roles.map(role => role.name)).toEqual([
      '@everyone',
      'Moderadores',
    ]);
  });

  it('al propietario le muestra todos los roles', async () => {
    const {result} = await setup('mateo', [member('mateo', ['@everyone'])]);

    await waitFor(() => expect(result.current.isLoading).toBe(false));

    expect(result.current.roles).toHaveLength(4);
  });

  it('sin roles propios solo deja el rol base, que es el único que todos pueden tocar', async () => {
    const {result} = await setup('lucia', [member('lucia', ['@everyone'])]);

    await waitFor(() => expect(result.current.isLoading).toBe(false));

    expect(result.current.roles.map(role => role.name)).toEqual(['@everyone']);
  });

  it('si no se pudo cargar la fila propia, no ofrece roles de más', async () => {
    const {result} = await setup('lucia', []);

    await waitFor(() => expect(result.current.isLoading).toBe(false));

    expect(result.current.roles.map(role => role.name)).toEqual(['@everyone']);
  });
});

describe('useChannelSettingsViewModel · error de carga', () => {
  it('deja de cargar, informa el error y recupera el canal al reintentar', async () => {
    const serverRepository = {
      getServerDetail: jest
        .fn()
        .mockRejectedValueOnce(new Error('boom'))
        .mockResolvedValueOnce(serverDetail),
      listServerMembers: jest.fn().mockResolvedValue([]),
    } as unknown as ServerRepository;
    const roleRepository = {
      listRoles: jest.fn().mockResolvedValue([everyone]),
    } as unknown as RoleRepository;
    const channelRepository = {} as unknown as ChannelRepository;

    const {result} = await renderHook(() =>
      useChannelSettingsViewModel({
        channelId: CHANNEL_ID,
        serverId: SERVER_ID,
        channelRepository,
        serverRepository,
        roleRepository,
        onDeleted: jest.fn(),
        currentUsername: 'mateo',
      }),
    );

    await waitFor(() => expect(result.current.isLoading).toBe(false));
    expect(result.current.loadFailed).toBe(true);
    expect(result.current.channel).toBeNull();

    await act(async () => {
      result.current.reload();
    });

    await waitFor(() => expect(result.current.channel?.id).toBe(CHANNEL_ID));
    expect(result.current.loadFailed).toBe(false);
    expect(serverRepository.getServerDetail).toHaveBeenCalledTimes(2);
  });
});
