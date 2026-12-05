import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {ToastProvider} from '@discordia/design-system';

import type {Role} from '../../roles/model/RoleModel';
import {DefaultRoleDeletionError} from '../../roles/model/RoleErrors';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {ServerDetail, ServerMember} from '../model/ServerModel';
import {RolesContent} from '../view/components/RolesContent';

const server: ServerDetail = {
  id: 'server-1',
  name: 'Servidor',
  label: 'S',
  color: '#5B6EF5',
  ownerUsername: 'mateo',
  myPermissions: [],
  categories: [],
};

const moderator: Role = {
  roleId: 7,
  name: 'Moderador',
  color: '#5B6EF5',
  position: 1,
  permissions: ['view_channels', 'send_messages'],
};

/** Rol por defecto del servidor: no se le pueden gestionar miembros. */
const everyone: Role = {
  roleId: 6,
  name: '@everyone',
  color: '#99AAB5',
  position: 0,
  permissions: ['view_channels'],
};

const nico: ServerMember = {
  id: 'nico',
  name: 'Nico',
  initials: 'N',
  color: '#10B981',
  state: 'online',
  username: 'nico',
  photo: null,
  roles: [],
};

function repositoryMock(overrides: Partial<RoleRepository> = {}) {
  return {
    listRoles: jest.fn().mockResolvedValue([moderator]),
    createRole: jest.fn(),
    updateRole: jest.fn(),
    deleteRole: jest.fn().mockResolvedValue(undefined),
    listMembers: jest.fn().mockResolvedValue([]),
    assignRole: jest.fn(),
    removeRole: jest.fn(),
    ...overrides,
  } as jest.Mocked<RoleRepository>;
}

async function renderContent(
  repository: RoleRepository,
  roleId = 7,
  onExit?: () => void,
  listMembers: jest.Mock = jest.fn().mockResolvedValue([]),
) {
  await render(
    // ToastProvider: los errores del guardado se avisan con useToast.
    <ToastProvider>
      <RolesContent
        server={server}
        repository={repository}
        listMembers={listMembers}
        onExit={onExit}
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId(`role-row-${roleId}`)).toBeOnTheScreen(),
  );
  // El listado de miembros resuelve fuera de act:
  // dejamos terminar la promesa adentro del entorno de testing.
  await act(async () => {
    await Promise.resolve();
  });
  await fireEvent.press(screen.getByTestId(`role-row-${roleId}`));
}

describe('RolesContent – eliminar rol', () => {
  it('pide confirmación antes de borrar y cancela sin tocar el backend', async () => {
    const repository = repositoryMock();
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('role-form-delete'));

    expect(screen.getByTestId('role-form-delete-confirm')).toBeOnTheScreen();
    expect(screen.getByText(/¿Eliminar el rol/)).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('role-form-delete-cancel'));

    expect(screen.queryByTestId('role-form-delete-confirm')).toBeNull();
    expect(screen.getByTestId('role-form-submit')).toBeOnTheScreen();
    expect(repository.deleteRole).not.toHaveBeenCalled();
  });

  it('elimina el rol al confirmar y lo saca de la lista', async () => {
    const repository = repositoryMock();
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('role-form-delete'));
    await fireEvent.press(screen.getByTestId('role-form-delete-confirm'));

    await waitFor(() =>
      expect(repository.deleteRole).toHaveBeenCalledWith('server-1', 7),
    );
    await waitFor(() => expect(screen.queryByTestId('role-row-7')).toBeNull());
    expect(screen.queryByTestId('role-form-delete-confirm')).toBeNull();
  });

  // El catch de confirmDelete devolvía false sin avisar: un rechazo del backend (por ejemplo el
  // rol por defecto) cerraba el modal en silencio y el rol seguía en la lista sin explicación.
  it('avisa cuando el backend rechaza el borrado y deja el rol en la lista', async () => {
    const repository = repositoryMock();
    repository.deleteRole.mockRejectedValueOnce(
      new DefaultRoleDeletionError(
        'Este rol es el rol por defecto del servidor. Dejalo de configurar como rol por defecto antes de eliminarlo.',
      ),
    );
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('role-form-delete'));
    await fireEvent.press(screen.getByTestId('role-form-delete-confirm'));

    await waitFor(() =>
      expect(screen.getByTestId('roles-delete-error')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText(
        /Dejalo de configurar como rol por defecto antes de eliminarlo/,
      ),
    ).toBeOnTheScreen();

    // El rol tiene que seguir en la lista: en compacto hace falta volver atrás para verlo.
    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a la lista de roles'}),
    );
    await waitFor(() =>
      expect(screen.getByTestId('role-row-7')).toBeOnTheScreen(),
    );
  });
});

describe('RolesContent – permisos', () => {
  it('muestra los permisos vigentes del rol seleccionado', async () => {
    await renderContent(repositoryMock());
    await fireEvent.press(screen.getByTestId('role-form-tab-permissions'));

    const toggle = (permission: string) =>
      screen.getByTestId(`permission-toggle-${permission}`).props
        .accessibilityState;

    expect(toggle('view_channels').checked).toBe(true);
    expect(toggle('send_messages').checked).toBe(true);
    expect(toggle('ban_members').checked).toBe(false);
  });

  it('crea los roles nuevos con agregar reacciones entre los permisos por defecto', async () => {
    const repository = repositoryMock({
      createRole: jest
        .fn()
        .mockResolvedValue({...moderator, roleId: 9, name: 'Nuevo'}),
    });
    await renderContent(repository);
    // renderContent abre un rol: en el layout compacto hay que volver a la lista para crear.
    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a la lista de roles'}),
    );

    await fireEvent.press(screen.getByTestId('create-role-button'));
    await fireEvent.press(screen.getByTestId('role-form-tab-permissions'));
    expect(
      screen.getByTestId('permission-toggle-add_reactions').props
        .accessibilityState.checked,
    ).toBe(true);
    await fireEvent.press(screen.getByTestId('role-form-tab-display'));
    await fireEvent.changeText(screen.getByTestId('role-form-name'), 'Nuevo');
    await fireEvent.press(screen.getByTestId('role-form-submit'));

    await waitFor(() =>
      expect(repository.createRole).toHaveBeenCalledWith(
        'server-1',
        expect.objectContaining({
          permissions: expect.arrayContaining([
            'view_channels',
            'send_messages',
            'add_reactions',
          ]),
        }),
      ),
    );
  });

  it('guarda únicamente los permisos cuando es lo único que cambió', async () => {
    const repository = repositoryMock({
      updateRole: jest.fn().mockResolvedValue({
        ...moderator,
        permissions: ['view_channels', 'send_messages', 'manage_roles'],
      }),
    });
    await renderContent(repository);
    await fireEvent.press(screen.getByTestId('role-form-tab-permissions'));

    await fireEvent.press(screen.getByTestId('permission-toggle-manage_roles'));
    await fireEvent.press(screen.getByTestId('role-form-submit'));

    await waitFor(() =>
      expect(repository.updateRole).toHaveBeenCalledWith('server-1', 7, {
        permissions: ['view_channels', 'send_messages', 'manage_roles'],
      }),
    );
  });

  it('avisa con un toast al guardar el rol', async () => {
    const repository = repositoryMock({
      updateRole: jest.fn().mockResolvedValue({...moderator}),
    });
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('role-form-submit'));

    await waitFor(() =>
      expect(screen.getByTestId('roles-save-success')).toBeOnTheScreen(),
    );
  });

  it('agrupa gestionar canales y gestionar categorías bajo la sección Canales y categorías', async () => {
    await renderContent(repositoryMock());
    await fireEvent.press(screen.getByTestId('role-form-tab-permissions'));

    expect(screen.getByText('Canales y categorías')).toBeTruthy();
    expect(screen.queryByText(/^Canales$/)).toBeNull();
    expect(screen.getByText('Gestionar canales')).toBeTruthy();
    expect(screen.getByText('Gestionar categorías')).toBeTruthy();
  });
});

describe('RolesContent – mobile', () => {
  it('renderiza el botón de volver a ajustes en la lista de roles cuando onExit está presente', async () => {
    const onExit = jest.fn();
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <RolesContent
          server={server}
          repository={repository}
          listMembers={jest.fn().mockResolvedValue([])}
          onExit={onExit}
        />
      </ToastProvider>,
    );
    await waitFor(() =>
      expect(screen.getByTestId('role-row-7')).toBeOnTheScreen(),
    );

    const backButton = screen.getByRole('button', {name: 'Volver a ajustes'});
    expect(backButton).toBeTruthy();
    await fireEvent.press(backButton);
    expect(onExit).toHaveBeenCalled();
  });

  it('permite volver de la edición a la lista y luego a ajustes', async () => {
    const onExit = jest.fn();
    await renderContent(repositoryMock(), 7, onExit);

    // renderContent hace press en el rol, por lo que en mobile pasa al formulario
    const backToListButton = screen.getByRole('button', {
      name: 'Volver a la lista de roles',
    });
    expect(backToListButton).toBeTruthy();
    await fireEvent.press(backToListButton);

    // De vuelta en la lista, el botón vuelve a ser volver a ajustes
    await waitFor(() => {
      expect(
        screen.getByRole('button', {
          name: 'Volver a ajustes',
        }),
      ).toBeTruthy();
    });
    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a ajustes'}),
    );
    expect(onExit).toHaveBeenCalled();
  });
});

describe('RolesContent – miembros de @everyone', () => {
  it('no ofrece gestionar los miembros de @everyone', async () => {
    const repository = repositoryMock({
      listRoles: jest.fn().mockResolvedValue([moderator, everyone]),
    });
    const listMembers = jest.fn().mockResolvedValue([nico]);

    await renderContent(repository, everyone.roleId, undefined, listMembers);

    // @everyone abre directo en sus permisos fijos y no tiene pestaña de miembros.
    expect(screen.queryByTestId('role-form-tab-members')).toBeNull();
    expect(screen.queryByTestId('member-search-input')).toBeNull();
    // El formulario muestra los permisos fijos de @everyone (ver, escribir, reaccionar), demás bloqueados.
    const state = (permission: string) =>
      screen.getByTestId(`permission-toggle-${permission}`).props
        .accessibilityState as {checked?: boolean; disabled?: boolean};
    expect(state('view_channels').checked).toBe(true);
    expect(state('send_messages').checked).toBe(true);
    expect(state('add_reactions').checked).toBe(true);
    expect(state('administrator').checked).toBe(false);
    expect(state('view_channels').disabled).toBe(true);
    expect(state('administrator').disabled).toBe(true);
  });

  it('sí ofrece gestionar los miembros de un rol normal', async () => {
    const listMembers = jest.fn().mockResolvedValue([nico]);
    await renderContent(repositoryMock(), 7, undefined, listMembers);

    expect(screen.getByText(/^Miembros \(\d+\)$/)).toBeOnTheScreen();
    // El listado está en su pestaña: no aparece de entrada.
    expect(screen.queryByTestId('member-search-input')).toBeNull();

    await fireEvent.press(screen.getByTestId('role-form-tab-members'));
    expect(screen.getByTestId('member-search-input')).toBeOnTheScreen();
    expect(screen.getByText('Nico')).toBeOnTheScreen();
    expect(screen.getByText('@nico')).toBeOnTheScreen();
  });

  it('asigna y quita el rol al alternar el switch del miembro', async () => {
    const listMembers = jest.fn().mockResolvedValue([nico]);
    const repository = repositoryMock({
      assignRole: jest
        .fn()
        .mockResolvedValue({roleId: 7, memberUsername: 'nico'}),
      removeRole: jest.fn().mockResolvedValue(undefined),
    });
    await renderContent(repository, 7, undefined, listMembers);

    await fireEvent.press(screen.getByTestId('role-form-tab-members'));

    const toggle = () => screen.getByTestId('toggle-role-member-nico');
    expect(toggle().props.accessibilityState.checked).toBe(false);

    // Marca: asigna el rol.
    await fireEvent.press(toggle());
    await waitFor(() =>
      expect(repository.assignRole).toHaveBeenCalledWith('server-1', 'nico', 7),
    );
    expect(toggle().props.accessibilityState.checked).toBe(true);

    // Desmarca: quita el rol.
    await fireEvent.press(toggle());
    await waitFor(() =>
      expect(repository.removeRole).toHaveBeenCalledWith('server-1', 'nico', 7),
    );
    expect(toggle().props.accessibilityState.checked).toBe(false);
  });
});

describe('RolesContent – diseño', () => {
  it('separa @everyone como rol base que tienen todos los miembros', async () => {
    const repository = repositoryMock({
      listRoles: jest.fn().mockResolvedValue([moderator, everyone]),
    });
    await renderContent(repository);
    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a la lista de roles'}),
    );

    expect(screen.getByText('Rol base')).toBeOnTheScreen();
    expect(screen.getByText('Todos los miembros')).toBeOnTheScreen();
    expect(screen.queryByText('Sin asignar')).toBeNull();
  });

  it('elige el color desde la paleta y lo guarda', async () => {
    const repository = repositoryMock({
      updateRole: jest.fn().mockResolvedValue({...moderator, color: '#ED4245'}),
    });
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('role-form-color-preset-#ED4245'));
    await fireEvent.press(screen.getByTestId('role-form-submit'));

    await waitFor(() =>
      expect(repository.updateRole).toHaveBeenCalledWith('server-1', 7, {
        color: '#ED4245',
      }),
    );
  });

  it('ofrece eliminar el rol con un botón con texto', async () => {
    await renderContent(repositoryMock());

    expect(screen.getByTestId('role-form-delete')).toHaveTextContent(
      /Eliminar rol/,
    );
  });
});
