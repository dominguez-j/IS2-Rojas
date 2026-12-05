import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import {
  RoleAccessDeniedError,
  RoleNameAlreadyExistsError,
} from '../model/RoleErrors';
import type {Role} from '../model/RoleModel';
import type {RoleRepository} from '../model/RoleRepository';
import {RolesScreen} from '../view/RolesScreen';

const SERVER_ID = 'server-1';

const moderator: Role = {
  roleId: 7,
  name: 'Moderador',
  color: '#5B6EF5',
  position: 1,
  permissions: ['view_channels'],
};

const admin: Role = {
  roleId: 8,
  name: 'Admin',
  color: '#F59E0B',
  position: 2,
  permissions: [],
};

/** Rol por defecto: posición 0, no se elimina ni se le gestionan miembros. */
const everyone: Role = {
  roleId: 6,
  name: '@everyone',
  color: '#99AAB5',
  position: 0,
  permissions: [],
};

/** Rol nuevo, con id propio: el backend asigna el `roleId`, nunca repite uno. */
const created: Role = {
  roleId: 9,
  name: 'Soporte',
  color: '#10B981',
  position: 2,
  permissions: [],
};

function repositoryMock(overrides: Partial<RoleRepository> = {}) {
  return {
    listRoles: jest.fn().mockResolvedValue([moderator, admin]),
    createRole: jest.fn().mockResolvedValue(created),
    updateRole: jest.fn().mockResolvedValue({...moderator, name: 'Moderación'}),
    deleteRole: jest.fn().mockResolvedValue(undefined),
    listMembers: jest.fn().mockResolvedValue(['nico', 'ana']),
    assignRole: jest
      .fn()
      .mockResolvedValue({roleId: 7, memberUsername: 'nico'}),
    removeRole: jest.fn().mockResolvedValue(undefined),
    ...overrides,
  } as jest.Mocked<RoleRepository>;
}

async function renderScreen(repository: RoleRepository) {
  await render(
    <ToastProvider>
      <RolesScreen serverId={SERVER_ID} repository={repository} />
    </ToastProvider>,
  );
  await waitFor(() => expect(screen.queryByTestId('roles-loading')).toBeNull());
}

describe('RolesScreen', () => {
  it('lista los roles ordenados por posición', async () => {
    await renderScreen(repositoryMock());

    expect(screen.getByText('Moderador')).toBeOnTheScreen();
    expect(screen.getByText('Admin')).toBeOnTheScreen();
    expect(screen.getByTestId('role-position-7')).toHaveTextContent(
      'Posición 1',
    );
  });

  it('avisa que el servidor no tiene roles', async () => {
    await renderScreen(
      repositoryMock({listRoles: jest.fn().mockResolvedValue([])}),
    );

    expect(screen.getByTestId('roles-empty')).toHaveTextContent(
      'Este servidor todavía no tiene roles. Creá uno para empezar.',
    );
  });

  it('muestra el error de permisos cuando el backend responde 403', async () => {
    const repository = repositoryMock({
      listRoles: jest.fn().mockRejectedValue(new RoleAccessDeniedError()),
    });

    await renderScreen(repository);

    expect(
      screen.getByText(
        'Solo el propietario del servidor puede administrar los roles.',
      ),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('roles-empty')).toHaveTextContent(
      'No se pudieron cargar los roles del servidor.',
    );
  });

  it('valida el color antes de llamar al backend', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);

    await fireEvent.press(screen.getByTestId('open-create-role-button'));
    await fireEvent.changeText(
      screen.getByTestId('text-input-name-create-role-form'),
      'Moderador',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-color-create-role-form'),
      'azul',
    );
    await fireEvent.press(screen.getByTestId('create-role-submit-button'));

    expect(
      screen.getByText('El color debe tener el formato #RRGGBB'),
    ).toBeOnTheScreen();
    expect(repository.createRole).not.toHaveBeenCalled();
  });

  it('crea un rol y avisa por toast', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);

    await fireEvent.press(screen.getByTestId('open-create-role-button'));
    await fireEvent.changeText(
      screen.getByTestId('text-input-name-create-role-form'),
      '  Moderador  ',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-color-create-role-form'),
      '#5B6EF5',
    );
    await fireEvent.press(screen.getByTestId('create-role-submit-button'));

    await waitFor(() =>
      expect(repository.createRole).toHaveBeenCalledWith(SERVER_ID, {
        name: 'Moderador',
        color: '#5B6EF5',
      }),
    );
    await waitFor(() =>
      expect(screen.getByTestId('create-role-success-toast')).toBeOnTheScreen(),
    );
  });

  it('traduce el 409 de nombre repetido y deja el modal abierto', async () => {
    const repository = repositoryMock({
      createRole: jest.fn().mockRejectedValue(new RoleNameAlreadyExistsError()),
    });
    await renderScreen(repository);

    await fireEvent.press(screen.getByTestId('open-create-role-button'));
    await fireEvent.changeText(
      screen.getByTestId('text-input-name-create-role-form'),
      'Moderador',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-color-create-role-form'),
      '#5B6EF5',
    );
    await fireEvent.press(screen.getByTestId('create-role-submit-button'));

    await waitFor(() =>
      expect(
        screen.getByText('Ya existe un rol con ese nombre en el servidor.'),
      ).toBeOnTheScreen(),
    );
    expect(screen.getByTestId('create-role-modal')).toBeOnTheScreen();
  });

  it('elimina un rol y lo saca de la lista', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Eliminar Moderador'}),
    );

    await waitFor(() =>
      expect(repository.deleteRole).toHaveBeenCalledWith(SERVER_ID, 7),
    );
    await waitFor(() => expect(screen.queryByTestId('role-row-7')).toBeNull());
    expect(screen.getByTestId('role-row-8')).toBeOnTheScreen();
  });

  it('pide los miembros del servidor y los del rol al abrir el modal', async () => {
    const repository = repositoryMock({
      listMembers: jest
        .fn()
        .mockImplementation(async (_serverId: string, roleId?: number) =>
          roleId === undefined ? ['nico', 'ana'] : ['nico'],
        ),
    });
    await renderScreen(repository);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Miembros de Moderador'}),
    );

    await waitFor(() =>
      expect(repository.listMembers).toHaveBeenCalledTimes(2),
    );
    expect(repository.listMembers).toHaveBeenCalledWith(SERVER_ID);
    expect(repository.listMembers).toHaveBeenCalledWith(SERVER_ID, 7);
    await waitFor(() =>
      expect(screen.getByTestId('toggle-role-nico')).toBeOnTheScreen(),
    );
  });

  it('asigna el rol a un miembro que todavía no lo tiene', async () => {
    const repository = repositoryMock({
      listMembers: jest
        .fn()
        .mockImplementation(async (_serverId: string, roleId?: number) =>
          roleId === undefined ? ['nico', 'ana'] : [],
        ),
    });
    await renderScreen(repository);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Miembros de Moderador'}),
    );
    await waitFor(() =>
      expect(screen.getByTestId('toggle-role-nico')).toBeOnTheScreen(),
    );

    await fireEvent.press(screen.getByTestId('toggle-role-nico'));

    await waitFor(() =>
      expect(repository.assignRole).toHaveBeenCalledWith(SERVER_ID, 'nico', 7),
    );
  });

  it('quita el rol a un miembro que lo tiene', async () => {
    const repository = repositoryMock({
      listMembers: jest
        .fn()
        .mockImplementation(async (_serverId: string, roleId?: number) =>
          roleId === undefined ? ['nico', 'ana'] : ['nico'],
        ),
    });
    await renderScreen(repository);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Miembros de Moderador'}),
    );
    await waitFor(() =>
      expect(screen.getByTestId('toggle-role-nico')).toBeOnTheScreen(),
    );

    await fireEvent.press(screen.getByTestId('toggle-role-nico'));

    await waitFor(() =>
      expect(repository.removeRole).toHaveBeenCalledWith(SERVER_ID, 'nico', 7),
    );
  });

  it('no deja gestionar miembros de @everyone', async () => {
    const repository = repositoryMock({
      listRoles: jest.fn().mockResolvedValue([everyone, moderator, admin]),
    });
    await renderScreen(repository);

    expect(
      screen.queryByRole('button', {name: 'Miembros de @everyone'}),
    ).toBeNull();
    expect(
      screen.queryByRole('button', {name: 'Eliminar @everyone'}),
    ).toBeNull();
    expect(
      screen.getByRole('button', {name: 'Editar @everyone'}),
    ).toBeOnTheScreen();
    expect(repository.listMembers).not.toHaveBeenCalled();

    // El resto de los roles conserva el acceso a sus miembros.
    expect(
      screen.getByRole('button', {name: 'Miembros de Moderador'}),
    ).toBeOnTheScreen();
  });
});
