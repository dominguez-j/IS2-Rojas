import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {UserProfileRepository} from '@discordia/design-system';
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerDetail, ServerMember} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {MembersContent} from '../view/components/MembersContent';
import type {OwnershipTransferRepository} from '../../transferOwnership/model/OwnershipTransferRepository';
import type {Role} from '../../roles/model/RoleModel';

const server: ServerDetail = {
  id: 'server-1',
  name: 'Devs Club',
  label: 'DC',
  color: '#2DD4A8',
  ownerUsername: 'nova',
  // Permisos que el backend calcularía para nova (rol Admin, ver más abajo): con `[]` no
  // podría moderar aunque el rol tenga los permisos, porque la fuente es el detalle.
  myPermissions: ['kick_members', 'ban_members'],
  categories: [],
};

function buildMember(
  id: string,
  username: string,
  roles: string[] = [],
): ServerMember {
  return {
    id,
    name: username,
    initials: username.slice(0, 2).toUpperCase(),
    color: '#2DD4A8',
    state: 'online',
    username,
    roles,
  };
}

const members = [
  buildMember('profile-nova', 'nova', ['Admin']),
  buildMember('profile-vale', 'vale'),
];

/** Rol de administrador con permisos de moderación: posición alta. */
const adminRole: Role = {
  roleId: 1,
  name: 'Admin',
  color: '#EF4444',
  position: 2,
  permissions: ['kick_members', 'ban_members'],
};

/** Rol de moderador: posición media, sin permisos de moderación. */
const modRole: Role = {
  roleId: 2,
  name: 'Mod',
  color: '#3B82F6',
  position: 1,
  permissions: ['view_channels'],
};

function repositoryMock(
  membersToRender: ServerMember[] = members,
): jest.Mocked<ServerRepository> {
  return {
    listServers: jest.fn(),
    getServerDetail: jest.fn(),
    updateServer: jest.fn(),
    moveChannelToCategory: jest.fn(),
    reorderCategory: jest.fn(),
    deleteServer: jest.fn(),
    deleteCategory: jest.fn(),
    updateCategory: jest.fn(),
    listServerMembers: jest.fn().mockResolvedValue(membersToRender),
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
    listMessages: jest.fn(),
    searchMessages: jest.fn().mockResolvedValue({items: [], total: 0}),
    sendMessage: jest.fn(),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    editMessage: jest.fn(),
    deleteMessage: jest.fn(),
    toggleReaction: jest.fn(),
    listDirectMessages: jest.fn(),
  };
}

function transferRepositoryMock(): jest.Mocked<OwnershipTransferRepository> {
  return {
    requestTransfer: jest.fn(),
    getPendingTransfer: jest.fn().mockResolvedValue(null),
    listReceivedTransfers: jest.fn().mockResolvedValue([]),
    acceptTransfer: jest.fn(),
    rejectTransfer: jest.fn(),
  };
}

/** Roles por defecto: Admin con permisos de moderación (position 2). */
const defaultRoles: Role[] = [adminRole];

async function renderContent(
  currentUsername?: string | null,
  roles: Role[] = defaultRoles,
  membersToRender: ServerMember[] = members,
  configureRepository?: (repository: jest.Mocked<ServerRepository>) => void,
) {
  const repository = repositoryMock(membersToRender);
  configureRepository?.(repository);
  // La carga de miembros resuelve fuera de act: renderizamos dentro del
  // entorno de testing para que los setState no disparen la advertencia.
  await act(async () => {
    await render(
      <ToastProvider>
        <MembersContent
          server={server}
          repository={repository}
          currentUsername={currentUsername}
          roles={roles}
          transferRepository={transferRepositoryMock()}
          testID="settings-members-content"
        />
      </ToastProvider>,
    );
  });
  await waitFor(() =>
    expect(screen.getByTestId('member-actions-profile-vale')).toBeOnTheScreen(),
  );
  return repository;
}

/** Abre el menú de acciones del miembro `vale` y elige una opción. */
async function openModerationOption(option: 'Banear' | 'Expulsar') {
  await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
  await waitFor(() => expect(screen.getByText(option)).toBeOnTheScreen());
  await fireEvent.press(screen.getByText(option));
  await waitFor(() =>
    expect(
      screen.getByTestId('member-moderation-modal-card'),
    ).toBeOnTheScreen(),
  );
}

describe('MembersContent (ajustes → miembros)', () => {
  it('muestra la miniatura liviana del miembro en los ajustes', async () => {
    await renderContent('nova', defaultRoles, [
      buildMember('profile-nova', 'nova', ['Admin']),
      {...buildMember('profile-vale', 'vale'), photo: 'blob:tn-vale'},
    ]);

    expect(
      screen.getByTestId('settings-member-avatar-profile-vale-image').props
        .source,
    ).toEqual({uri: 'blob:tn-vale'});
  });

  it('no ofrece banear/expulsar/transferir en la fila de la cuenta actual', async () => {
    await renderContent('nova');

    expect(screen.queryByTestId('member-actions-profile-nova')).toBeNull();
    expect(screen.getByTestId('member-actions-profile-vale')).toBeOnTheScreen();
  });

  it('ofrece las acciones en todas las filas si la sesión no tiene username', async () => {
    await renderContent(null);

    expect(screen.getByTestId('member-actions-profile-nova')).toBeOnTheScreen();
    expect(screen.getByTestId('member-actions-profile-vale')).toBeOnTheScreen();
  });

  it('abre el menú con las tres acciones sobre otro miembro', async () => {
    await renderContent('nova');

    await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));

    await waitFor(() => {
      expect(screen.getByText('Banear')).toBeOnTheScreen();
      expect(screen.getByText('Expulsar')).toBeOnTheScreen();
      expect(screen.getByText('Transferir propiedad')).toBeOnTheScreen();
    });
  });

  it('expulsa tras confirmar y saca al miembro de la lista', async () => {
    const repository = await renderContent('nova');

    await openModerationOption('Expulsar');

    expect(screen.getByText('¿Expulsar a vale?')).toBeOnTheScreen();
    await fireEvent.press(
      screen.getByTestId('member-moderation-modal-confirm'),
    );

    await waitFor(() =>
      expect(repository.kickMember).toHaveBeenCalledWith('server-1', 'vale'),
    );
    expect(repository.banMember).not.toHaveBeenCalled();
    await waitFor(() =>
      expect(screen.queryByTestId('member-actions-profile-vale')).toBeNull(),
    );
  });

  it('banea tras confirmar y aclara que no puede volver por invitación', async () => {
    const repository = await renderContent('nova');

    await openModerationOption('Banear');

    expect(screen.getByText('¿Banear a vale?')).toBeOnTheScreen();
    expect(
      screen.getByText(/no podrá volver a entrar por invitación/),
    ).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByTestId('member-moderation-modal-confirm'),
    );

    await waitFor(() =>
      expect(repository.banMember).toHaveBeenCalledWith('server-1', 'vale'),
    );
    expect(repository.kickMember).not.toHaveBeenCalled();
  });

  it('muestra el error del backend y deja al miembro en la lista', async () => {
    const repository = await renderContent('nova');
    repository.kickMember.mockRejectedValueOnce(
      new MemberModerationError(
        'El propietario del servidor no puede ser expulsado.',
      ),
    );

    await openModerationOption('Expulsar');
    await fireEvent.press(
      screen.getByTestId('member-moderation-modal-confirm'),
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('member-moderation-modal-error'),
      ).toBeOnTheScreen(),
    );
    expect(
      screen.getByText('El propietario del servidor no puede ser expulsado.'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('member-actions-profile-vale')).toBeOnTheScreen();
  });

  it('cierra la confirmación sin llamar al backend', async () => {
    const repository = await renderContent('nova');

    await openModerationOption('Expulsar');
    await fireEvent.press(screen.getByLabelText('Cancelar'));

    await waitFor(() =>
      expect(screen.queryByTestId('member-moderation-modal-card')).toBeNull(),
    );
    expect(repository.kickMember).not.toHaveBeenCalled();
    expect(repository.banMember).not.toHaveBeenCalled();
  });

  it('muestra dentro del modal el error al silenciar', async () => {
    await renderContent('nova', defaultRoles, members, repository => {
      repository.muteMember.mockRejectedValueOnce(
        new MemberModerationError('No se pudo silenciar al miembro.'),
      );
    });

    await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
    await fireEvent.press(await screen.findByText('Silenciar'));
    await fireEvent.press(screen.getByTestId('mute-member-modal-confirm'));

    await waitFor(() =>
      expect(screen.getByTestId('mute-member-modal-error')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText('No se pudo silenciar al miembro.'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('mute-member-modal')).toBeOnTheScreen();
  });

  it('avisa en pantalla si falla quitar el silencio', async () => {
    await renderContent('nova', defaultRoles, members, repository => {
      repository.listMutedMembers.mockResolvedValue([
        {
          username: 'vale',
          mutedBy: 'nova',
          mutedAt: '2026-01-01T00:00:00Z',
          mutedUntil: '2026-01-02T00:00:00Z',
        },
      ]);
      repository.unmuteMember.mockRejectedValueOnce(
        new MemberModerationError('No se pudo quitar el silencio.'),
      );
    });

    await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
    await fireEvent.press(await screen.findByText('Quitar silencio'));

    await waitFor(() =>
      expect(screen.getByTestId('mute-member-unmute-error')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText('No se pudo quitar el silencio.'),
    ).toBeOnTheScreen();
  });

  it('renderiza la lista de miembros de forma compacta en mobile omitiendo cabeceras fijas', async () => {
    await renderContent('nova');

    expect(screen.getByText('nova')).toBeOnTheScreen();
    expect(screen.getByText('@nova')).toBeOnTheScreen();
    expect(screen.getByText('vale')).toBeOnTheScreen();
    expect(screen.getByText('@vale')).toBeOnTheScreen();
    expect(screen.queryByText('Miembro desde')).toBeNull();
  });

  describe('jerarquía y permisos (CA2/CA3)', () => {
    /**
     * Renderiza con miembros, roles y permisos efectivos del propio usuario (los que el
     * backend devolvería en `myPermissions`) para los casos de jerarquía.
     */
    async function renderWithMembers(
      membersToRender: ServerMember[],
      rolesToRender: Role[],
      currentUsername: string,
      myPermissions: string[] = server.myPermissions,
    ) {
      const repository = repositoryMock(membersToRender);
      await act(async () => {
        await render(
          <ToastProvider>
            <MembersContent
              // Server sin propietario: la jerarquía la deciden solo los roles.
              server={{...server, ownerUsername: '', myPermissions}}
              repository={repository}
              currentUsername={currentUsername}
              roles={rolesToRender}
              transferRepository={transferRepositoryMock()}
              testID="settings-members-content"
            />
          </ToastProvider>,
        );
      });
    }

    it('no ofrece moderar a un miembro con rol superior', async () => {
      // nova es Admin (position 2); vale tiene Owner (position 3, superior).
      const superiorRole: Role = {
        roleId: 3,
        name: 'Owner',
        color: '#EF4444',
        position: 3,
        permissions: ['kick_members', 'ban_members'],
      };
      const membersWithSuperior = [
        buildMember('profile-nova', 'nova', ['Admin']),
        buildMember('profile-vale', 'vale', ['Owner']),
      ];
      await renderWithMembers(
        membersWithSuperior,
        [adminRole, superiorRole],
        'nova',
      );
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
      await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
      await waitFor(() => {
        expect(screen.getByText('Reportar')).toBeOnTheScreen();
        expect(screen.queryByText('Banear')).toBeNull();
        expect(screen.queryByText('Expulsar')).toBeNull();
      });
    });

    it('no ofrece moderar a un miembro con rol de igual posición', async () => {
      // Ambos tienen Admin (position 2): no se pueden moderar entre sí.
      const membersWithSameRole = [
        buildMember('profile-nova', 'nova', ['Admin']),
        buildMember('profile-vale', 'vale', ['Admin']),
      ];
      await renderWithMembers(membersWithSameRole, [adminRole], 'nova');
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
      await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
      await waitFor(() => {
        expect(screen.getByText('Reportar')).toBeOnTheScreen();
        expect(screen.queryByText('Banear')).toBeNull();
        expect(screen.queryByText('Expulsar')).toBeNull();
      });
    });

    it('ofrece moderar a un miembro con rol inferior', async () => {
      // nova es Admin (position 2); vale tiene Mod (position 1, inferior).
      const membersWithInferior = [
        buildMember('profile-nova', 'nova', ['Admin']),
        buildMember('profile-vale', 'vale', ['Mod']),
      ];
      await renderWithMembers(
        membersWithInferior,
        [adminRole, modRole],
        'nova',
      );
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
    });

    it('no ofrece moderar si no tenés permisos de moderación', async () => {
      // nova tiene rol Mod (position 1) sin kick_members ni ban_members.
      const membersNoPerms = [
        buildMember('profile-nova', 'nova', ['Mod']),
        buildMember('profile-vale', 'vale'),
      ];
      await renderWithMembers(membersNoPerms, [modRole], 'nova', []);
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
      await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
      await waitFor(() => {
        expect(screen.getByText('Reportar')).toBeOnTheScreen();
        expect(screen.queryByText('Banear')).toBeNull();
        expect(screen.queryByText('Expulsar')).toBeNull();
      });
    });

    it('no ofrece moderar si el detalle no trae los permisos, aunque el rol sí los tenga', async () => {
      // La fuente de permisos es `myPermissions` del detalle (lo que el backend calcularía),
      // no la lista de roles del servidor.
      const membersNoPerms = [
        buildMember('profile-nova', 'nova', ['Admin']),
        buildMember('profile-vale', 'vale'),
      ];
      await renderWithMembers(membersNoPerms, [adminRole], 'nova', []);
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
      await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
      await waitFor(() => {
        expect(screen.getByText('Reportar')).toBeOnTheScreen();
        expect(screen.queryByText('Banear')).toBeNull();
        expect(screen.queryByText('Expulsar')).toBeNull();
      });
    });

    it('no ofrece moderar a un miembro sin roles aunque el servidor tenga un Admin', async () => {
      // Regresión: leer la posición y los permisos del catálogo completo del servidor
      // hacía que cualquiera heredara el rol más alto y sus permisos. Acá los permisos sí
      // están (viene del detalle): lo que bloquea es la posición 0 de ambos.
      const membersNoRoles = [
        buildMember('profile-nova', 'nova'),
        buildMember('profile-vale', 'vale'),
      ];
      await renderWithMembers(membersNoRoles, [adminRole], 'nova');
      await waitFor(() =>
        expect(
          screen.getByTestId('member-actions-profile-vale'),
        ).toBeOnTheScreen(),
      );
      await fireEvent.press(screen.getByTestId('member-actions-profile-vale'));
      await waitFor(() => {
        expect(screen.getByText('Reportar')).toBeOnTheScreen();
        expect(screen.queryByText('Banear')).toBeNull();
        expect(screen.queryByText('Expulsar')).toBeNull();
      });
    });
  });
});

it('usa el perfil propio cacheado en ajustes aunque el perfil remoto todavía no responda', async () => {
  const ownRepository = {
    getCompactProfile: jest.fn().mockResolvedValue({
      username: 'nova',
      alias: 'Nova cacheada',
      description: '',
      state: 'online',
      fallbackColor: '#123456',
      photo: 'memory:nova',
    }),
    getUserProfile: jest.fn().mockReturnValue(new Promise(() => {})),
  } as unknown as UserProfileRepository;
  const repository = repositoryMock([
    {...members[0]!, profileStatus: 'loading'},
  ]);
  await render(
    <ToastProvider>
      <ProfileProvider repository={ownRepository}>
        <MembersContent
          server={server}
          repository={repository}
          roles={defaultRoles}
          currentUsername="nova"
        />
      </ProfileProvider>
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByText('Nova cacheada')).toBeOnTheScreen(),
  );
  expect(
    screen.queryByTestId('settings-member-skeleton-profile-nova'),
  ).toBeNull();
});
