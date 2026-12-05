import React from 'react';
import {signal} from '@preact/signals-react';
import {
  ProfileProvider,
  useProfile,
} from '../../../shared/profile/ProfileProvider';
import type {CachedThumbnail} from '../../../shared/cache/PublicProfileCacheStore';
import type {PublicProfileRepository} from '../model/PublicProfileRepository';
import {useIsCompactLayout} from '../../../shared/layout/useIsCompactLayout';
import {
  act,
  fireEvent,
  render,
  screen,
  userEvent,
  waitFor,
  within,
} from '@testing-library/react-native';
import {
  Platform,
  Pressable,
  StyleSheet,
  Text as NativeText,
} from 'react-native';

import {
  USER_ALIAS_MAX_LENGTH,
  USER_DESCRIPTION_MAX_LENGTH,
  colors,
  spacing,
  ToastProvider,
  UserFooter,
  UserProfileRepository,
  useUserProfileViewModel,
} from '@discordia/design-system';
import {UserProfileModal} from '../view/UserProfileModal';
import {pickAvatarImage} from '../../../../../../packages/design-system/src/components/user/pickAvatarImage';

jest.mock('../../../shared/layout/useIsCompactLayout', () => ({
  useIsCompactLayout: jest.fn(() => false),
}));

jest.mock(
  '../../../../../../packages/design-system/src/components/user/pickAvatarImage',
  () => ({
    pickAvatarImage: jest.fn(),
  }),
);

// Las pruebas del modal ejercitan el borrador y su confirmación; los gestos nativos del picker se prueban en la librería.
jest.mock('reanimated-color-picker', () => {
  const React = jest.requireActual<typeof import('react')>('react');
  const {Pressable, Text, View} =
    jest.requireActual<typeof import('react-native')>('react-native');
  return {
    __esModule: true,
    default: ({
      children,
      onChangeJS,
    }: {
      children: React.ReactNode;
      onChangeJS: (color: {hex: string}) => void;
    }) =>
      React.createElement(
        View,
        null,
        children,
        React.createElement(
          Pressable,
          {
            accessibilityRole: 'button',
            accessibilityLabel: 'Elegir color de prueba',
            onPress: () => onChangeJS({hex: '#F23030'}),
          },
          React.createElement(Text, null, 'Elegir color de prueba'),
        ),
      ),
    Panel1: View,
    HueSlider: View,
  };
});

async function renderModal(
  visible: boolean,
  onLogout?: () => void,
  onClose: () => void = jest.fn(),
  withFooter = false,
  blurred = true,
  photo = '',
  configureRepository?: (repository: UserProfileRepository) => void,
) {
  const mockProfile = {
    profileId: '00000000-0000-0000-0000-000000000001',
    username: 'testuser',
    alias: 'testuser',
    email: 'test@example.com',
    description: 'Este es mi perfil de prueba',
    photo,
    createdAt: '2024-01-01',
    statusText: '',
    state: 'online' as const,
  };

  const repository: UserProfileRepository = {
    getUserProfile: jest.fn().mockResolvedValue(mockProfile),
    // Simula el PATCH real: el backend devuelve el perfil con los cambios
    // aplicados (alias/description), no el mock estático.
    updateUserProfile: jest
      .fn()
      .mockImplementation(async changes => ({...mockProfile, ...changes})),
  };

  configureRepository?.(repository);

  function ProfileModalHarness() {
    const viewModel = useUserProfileViewModel(repository);

    React.useEffect(() => {
      viewModel.loadProfile().catch(() => {});
      // eslint-disable-next-line react-hooks/exhaustive-deps
    }, []);

    return (
      <>
        <UserProfileModal
          viewModel={viewModel}
          visible={visible}
          onClose={onClose}
          onLogout={onLogout}
          blurred={blurred}
        />
        {withFooter && viewModel.userProfile ? (
          <UserFooter
            profile={viewModel.userProfile}
            avatarUri={viewModel.avatarUri}
            onPress={jest.fn()}
            muted={false}
            deafened={false}
            onToggleMute={jest.fn()}
            onToggleDeafen={jest.fn()}
          />
        ) : null}
      </>
    );
  }

  await act(async () => {
    await render(
      <ToastProvider>
        <ProfileModalHarness />
      </ToastProvider>,
    );
    // Dejamos que el event loop vacíe las promesas pendientes (el getUserProfile)
    await new Promise(resolve => setTimeout(resolve, 10));
  });

  return {repository, onClose};
}

describe('UserProfileModal', () => {
  it('en el perfil móvil deja las acciones de cuenta dentro del scroll', async () => {
    jest.mocked(useIsCompactLayout).mockReturnValue(true);
    try {
      await renderModal(true, jest.fn());

      const scroll = screen.getByTestId('user-profile-scroll');
      expect(
        within(scroll).getByRole('button', {name: 'Cerrar sesión'}),
      ).toBeOnTheScreen();
      expect(
        within(scroll).queryByRole('button', {name: 'Guardar cambios'}),
      ).toBeNull();
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeOnTheScreen();
    } finally {
      jest.mocked(useIsCompactLayout).mockReturnValue(false);
    }
  });

  it('muestra el avatar, color y presencia cacheados mientras espera al servicio', async () => {
    let rejectProfile!: (error: Error) => void;
    const onLogout = jest.fn();
    const cached = {
      username: 'mateo',
      alias: 'Mateo guardado',
      state: 'idle' as const,
      description: 'Una descripción guardada',
      fallbackColor: '#123456',
      photo: null,
    };
    const repository: UserProfileRepository = {
      getCompactProfile: jest.fn().mockResolvedValue(cached),
      getUserProfile: jest.fn(
        () =>
          new Promise((_, reject) => {
            rejectProfile = reject;
          }),
      ),
      updateUserProfile: jest.fn(),
    };
    function Harness() {
      const vm = useUserProfileViewModel(repository);
      const {loadProfile} = vm;
      React.useEffect(() => {
        void loadProfile();
      }, [loadProfile]);
      return (
        <ToastProvider>
          <UserProfileModal
            viewModel={vm}
            visible
            onClose={jest.fn()}
            onLogout={onLogout}
          />
        </ToastProvider>
      );
    }

    await render(<Harness />);
    await waitFor(() =>
      expect(screen.getByText('Mateo guardado')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText('Cargando información del perfil...'),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Cerrar sesión'}),
    ).toBeOnTheScreen();
    expect(
      StyleSheet.flatten(
        screen.getByTestId('cached-profile-avatar').props.style,
      ),
    ).toMatchObject({backgroundColor: '#123456', borderColor: colors.warning});
    expect(
      StyleSheet.flatten(
        screen.getByTestId('cached-profile-state-indicator').props.style,
      ),
    ).toMatchObject({backgroundColor: colors.warning});
    expect(screen.queryByText('Ausente')).toBeNull();

    await act(async () => {
      rejectProfile(new Error('sin conexión'));
    });
    await waitFor(() =>
      expect(
        screen.getByText(
          'No pudimos actualizar la información. Se muestra tu perfil guardado.',
        ),
      ).toBeOnTheScreen(),
    );
    expect(screen.getByText('Mateo guardado')).toBeOnTheScreen();
    expect(screen.getByText('Una descripción guardada')).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Reintentar carga de perfil'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Cerrar sesión'}),
    ).toBeOnTheScreen();
    expect(screen.queryByRole('button', {name: 'Guardar cambios'})).toBeNull();
    const user = userEvent.setup({delay: 0});
    await user.press(screen.getByRole('button', {name: 'Cerrar sesión'}));
    await user.press(
      screen.getByRole('button', {name: 'Confirmar cierre de sesión'}),
    );
    expect(onLogout).toHaveBeenCalledTimes(1);
  });

  it('actualiza el contenido sin reemplazar la tarjeta cuando llega el perfil remoto', async () => {
    let resolveProfile!: (profile: {
      profileId: string;
      username: string;
      alias: string;
      email: string;
      description: string;
      photo: string;
      createdAt: string;
      statusText: string;
      state: 'online';
    }) => void;
    const cached = {
      username: 'mateo',
      alias: 'Alias anterior',
      description: 'Bio anterior',
      state: 'idle' as const,
      fallbackColor: '#123456',
      photo: null,
    };
    const repository: UserProfileRepository = {
      getCompactProfile: jest.fn().mockResolvedValue(cached),
      getUserProfile: jest.fn(
        () =>
          new Promise(resolve => {
            resolveProfile = resolve;
          }),
      ),
      updateUserProfile: jest.fn(),
    };
    function Harness() {
      const vm = useUserProfileViewModel(repository);
      const {loadProfile} = vm;
      React.useEffect(() => {
        void loadProfile();
      }, [loadProfile]);
      return (
        <ToastProvider>
          <UserProfileModal viewModel={vm} visible onClose={jest.fn()} />
        </ToastProvider>
      );
    }

    await render(<Harness />);
    await screen.findByText('Bio anterior');
    const card = screen.getByTestId('user-profile-modal');
    const scroll = screen.getByTestId('user-profile-scroll');
    await act(async () =>
      resolveProfile({
        profileId: 'profile-1',
        username: 'mateo',
        alias: 'Alias nuevo',
        email: 'mateo@example.com',
        description: 'Bio nueva',
        photo: '',
        createdAt: '2026-01-01',
        statusText: '',
        state: 'online',
      }),
    );

    await screen.findByText('mateo@example.com');
    expect(screen.getByTestId('user-profile-modal')).toBe(card);
    expect(screen.getByTestId('user-profile-scroll')).toBe(scroll);
    expect(screen.getByText('Alias nuevo')).toBeOnTheScreen();
    expect(screen.getByText('Bio nueva')).toBeOnTheScreen();
    await userEvent
      .setup({delay: 0})
      .press(screen.getByRole('button', {name: 'Editar Alias'}));
    expect(screen.getByTestId('profile-field-alias-input').props.value).toBe(
      'Alias nuevo',
    );
    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();
  });

  it('descarta el toast de error al cerrar y no lo repite al reabrir', async () => {
    const repository: UserProfileRepository = {
      getUserProfile: jest.fn().mockResolvedValue({
        profileId: 'profile-1',
        username: 'mateo',
        alias: 'Mateo',
        email: 'mateo@example.com',
        description: '',
        photo: '',
        createdAt: '2026-01-01',
        statusText: '',
        state: 'online',
      }),
      updateUserProfile: jest.fn().mockRejectedValue(new Error('network')),
    };
    function Harness() {
      const [visible, setVisible] = React.useState(true);
      const vm = useUserProfileViewModel(repository);
      const {loadProfile} = vm;
      React.useEffect(() => {
        void loadProfile();
      }, [loadProfile]);
      return (
        <ToastProvider>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Reabrir"
            onPress={() => setVisible(true)}>
            <NativeText>Reabrir</NativeText>
          </Pressable>
          <UserProfileModal
            viewModel={vm}
            visible={visible}
            onClose={() => setVisible(false)}
          />
        </ToastProvider>
      );
    }
    const user = userEvent.setup({delay: 0});
    await render(<Harness />);
    await waitFor(
      () => expect(screen.getByText('mateo@example.com')).toBeOnTheScreen(),
      {timeout: 5000},
    );
    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    await fireEvent.changeText(
      screen.getByTestId('profile-field-alias-input'),
      'Nuevo alias',
    );
    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeEnabled(),
    );
    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));
    expect(repository.updateUserProfile).toHaveBeenCalled();
    await waitFor(() =>
      expect(screen.getByTestId('profile-modal-error-toast')).toBeOnTheScreen(),
    );
    await user.press(screen.getByRole('button', {name: 'Cerrar perfil'}));
    expect(screen.queryByTestId('profile-modal-error-toast')).toBeNull();
    await user.press(screen.getByRole('button', {name: 'Reabrir'}));
    expect(screen.queryByTestId('profile-modal-error-toast')).toBeNull();
  }, 15000);
  it('no muestra el modal cuando visible es false', async () => {
    await renderModal(false);
    expect(screen.queryByText('testuser')).toBeNull();
  });

  it('muestra el perfil con datos por defecto cuando visible es true', async () => {
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getAllByText('testuser').length).toBeGreaterThan(0),
    );
    expect(screen.getByTestId('profile-identity').props.style).toEqual(
      expect.objectContaining({
        flexDirection: 'column',
        alignItems: 'center',
      }),
    );
    expect(screen.getByTestId('profile-avatar-status-row').props.style).toEqual(
      expect.objectContaining({
        width: '100%',
        alignItems: 'center',
      }),
    );
    expect(
      screen.getByTestId('profile-custom-status-surface').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({width: '100%'}),
        expect.objectContaining({backgroundColor: '#14151B'}),
      ]),
    );
    expect(screen.getByText('test@example.com')).toBeOnTheScreen();
    expect(screen.getByTestId('user-profile-backdrop-blur')).toBeOnTheScreen();
    expect(screen.getByText('Este es mi perfil de prueba')).toBeOnTheScreen();
    expect(
      StyleSheet.flatten(
        screen.getByTestId('user-profile-scroll').props.contentContainerStyle,
      ),
    ).toMatchObject({
      paddingRight: Platform.OS === 'web' ? undefined : spacing.md,
    });
    expect(screen.getAllByText('En línea').length).toBeGreaterThan(0);
    expect(screen.getByTestId('profile-custom-status-text')).toHaveTextContent(
      '¿Qué estás haciendo?',
    );
  });

  it('permite mostrar el perfil sin blur manteniendo el backdrop', async () => {
    await renderModal(true, undefined, jest.fn(), false, false);

    expect(screen.queryByTestId('user-profile-backdrop-blur')).toBeNull();
    expect(screen.getByTestId('user-profile-backdrop')).toBeOnTheScreen();
  });

  it('muestra alias, el estado personalizado y Descripción', async () => {
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getAllByText('testuser').length).toBeGreaterThan(0),
    );
    expect(screen.getByText('Alias')).toBeOnTheScreen();
    expect(screen.getByTestId('profile-custom-status-text')).toHaveTextContent(
      '¿Qué estás haciendo?',
    );
    expect(screen.getByText('Descripción')).toBeOnTheScreen();
  });

  it('mantiene fijo el tamaño del modal al editar el alias', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    const initialStyle = screen.getByTestId('user-profile-modal').props.style;
    const initialAliasStyle = screen.getByTestId('profile-field-alias-surface')
      .props.style;
    expect(initialStyle).toEqual(
      expect.arrayContaining([
        expect.objectContaining({height: 860, maxHeight: '90%'}),
      ]),
    );
    expect(initialAliasStyle).toEqual(
      expect.arrayContaining([expect.objectContaining({height: 40})]),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    await fireEvent.changeText(
      screen.getByTestId('profile-field-alias-input'),
      'Alias editado',
    );

    expect(screen.getByTestId('user-profile-modal').props.style).toEqual(
      initialStyle,
    );
    expect(
      screen.getByTestId('profile-field-alias-surface').props.style,
    ).toEqual(initialAliasStyle);
  });

  it('omite el estado personalizado del perfil cuando está vacío', async () => {
    await renderModal(true);

    expect(screen.getByTestId('profile-custom-status-text')).toHaveTextContent(
      '¿Qué estás haciendo?',
    );
  });

  it('ofrece editar una nube vacía y no permite eliminarla', async () => {
    await renderModal(true);

    expect(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    ).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Eliminar estado personalizado'}),
    ).toBeNull();
  });

  it('mantiene el borde neutro del alias y lo resalta mientras tiene foco', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    const viewSurface = screen.getByTestId('profile-field-alias-surface');
    expect(viewSurface.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 1,
          borderColor: '#2A2C36',
        }),
      ]),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    const aliasInput = screen.getByTestId('profile-field-alias-input');
    await fireEvent(aliasInput, 'focus');
    expect(
      screen.getByTestId('profile-field-alias-surface').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 1,
          borderColor: '#2DD4A8',
        }),
      ]),
    );

    await act(async () => {
      aliasInput.props.onBlur();
      await new Promise(resolve => setTimeout(resolve, 0));
    });
    await waitFor(() => {
      expect(
        screen.getByTestId('profile-field-alias-surface').props.style,
      ).toEqual(
        expect.arrayContaining([
          expect.objectContaining({
            borderWidth: 1,
            borderColor: '#2A2C36',
          }),
        ]),
      );
    });
  });

  it('muestra el contador del alias solo mientras se edita', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    const aliasCounter = screen.getByTestId('profile-field-alias-counter-slot');
    const aliasCounterStyle = aliasCounter.props.style;
    expect(
      screen.queryByText(new RegExp(`/${USER_ALIAS_MAX_LENGTH}$`)),
    ).toBeNull();

    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    const aliasInput = screen.getByTestId('profile-field-alias-input');
    const aliasCount = `${aliasInput.props.value.length}/${USER_ALIAS_MAX_LENGTH}`;
    expect(aliasInput.props.maxLength).toBe(USER_ALIAS_MAX_LENGTH);
    expect(
      screen.getByTestId('profile-field-alias-counter-slot'),
    ).toHaveTextContent(aliasCount);
    expect(
      screen.getByTestId('profile-field-alias-counter-slot').props.style,
    ).toEqual(aliasCounterStyle);

    await act(async () => {
      fireEvent(aliasInput, 'blur');
      await new Promise(resolve => setTimeout(resolve, 0));
    });
    await waitFor(() =>
      expect(screen.queryByTestId('profile-field-alias-input')).toBeNull(),
    );
    expect(screen.queryByText(aliasCount)).toBeNull();

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    const descriptionInput = screen.getByTestId(
      'profile-field-description-input',
    );
    expect(
      screen.getByTestId('profile-field-description-counter-slot'),
    ).toHaveTextContent(
      `${descriptionInput.props.value.length}/${USER_DESCRIPTION_MAX_LENGTH}`,
    );
  });

  it('muestra el lápiz junto al placeholder vacío', async () => {
    await renderModal(true);

    expect(
      screen.getByRole('button', {name: 'Editar estado personalizado'}),
    ).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Eliminar estado personalizado'}),
    ).toBeNull();
  });

  it('permite insertar emojis en el estado personalizado', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    expect(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    ).toBeOnTheScreen();
    await user.press(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    );
    await user.press(screen.getByRole('button', {name: 'Emoji 😀'}));

    expect(screen.getByTestId('profile-custom-status-input').props.value).toBe(
      '😀',
    );
  });

  it('muestra el panel de emojis del estado en línea', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    );

    // Mismo criterio que el chat: en el flujo del campo, sin overlay.
    expect(screen.getByTestId('emoji-menu')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-popover-backdrop')).toBeNull();
    expect(screen.queryByTestId('emoji-sheet-backdrop')).toBeNull();
  });

  it('mantiene abierto el menú de emojis al elegir uno en el estado', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    );
    await user.press(screen.getByRole('button', {name: 'Emoji 😀'}));

    // El menú debe seguir abierto para permitir elegir más emojis.
    expect(screen.getByRole('button', {name: 'Emoji 😀'})).toBeOnTheScreen();

    await user.press(screen.getByRole('button', {name: 'Emoji 😃'}));
    expect(screen.getByTestId('profile-custom-status-input').props.value).toBe(
      '😀😃',
    );
  });

  it('guarda el estado con emojis elegido', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    );
    await user.press(screen.getByRole('button', {name: 'Emoji 😀'}));
    await user.press(screen.getByRole('button', {name: 'Emoji 😃'}));

    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('profile-custom-status-text'),
      ).toHaveTextContent('😀😃'),
    );
  });

  it('no borra el contenido al hacer click en Guardar después de elegir un emoji', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Insertar emoji en el estado'}),
    );
    await user.press(screen.getByRole('button', {name: 'Emoji 😀'}));

    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('profile-custom-status-text'),
      ).toHaveTextContent('😀'),
    );
  });

  it('muestra lápiz y papelera al abrir las acciones de una nube con texto', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Dibujando',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );

    await user.press(
      screen.getByRole('button', {
        name: 'Mostrar acciones del estado personalizado',
      }),
    );

    expect(
      screen.getByRole('button', {name: 'Editar estado personalizado'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Eliminar estado personalizado'}),
    ).toBeOnTheScreen();
  });

  it('mantiene visibles las acciones junto al estado en el perfil propio', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Dibujando',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );
    await user.press(
      screen.getByRole('button', {
        name: 'Mostrar acciones del estado personalizado',
      }),
    );

    expect(
      screen.getByRole('button', {name: 'Editar estado personalizado'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Eliminar estado personalizado'}),
    ).toBeOnTheScreen();
  });

  it('muestra el botón de emojis solo al editar la descripción', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    expect(screen.queryByRole('button', {name: 'Insertar emoji'})).toBeNull();

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    expect(
      screen.getByRole('button', {name: 'Insertar emoji'}),
    ).toBeOnTheScreen();

    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    expect(screen.getByRole('button', {name: 'Emoji 😀'})).toBeOnTheScreen();
  });

  it('muestra el panel de emojis en línea y lo cierra desde el botón', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    // Mismo criterio que el chat: el panel vive en el flujo del campo,
    // sin popover ni bottom sheet.
    expect(screen.getByTestId('emoji-menu')).toBeOnTheScreen();
    expect(screen.queryByTestId('emoji-popover-backdrop')).toBeNull();
    expect(screen.queryByTestId('emoji-sheet-backdrop')).toBeNull();

    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    expect(screen.queryByTestId('emoji-menu')).toBeNull();
  });

  it('mantiene abierto el menú de emojis tras elegir uno', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    await user.press(screen.getByRole('button', {name: 'Emoji 😀'}));

    expect(screen.getByRole('button', {name: 'Emoji 😃'})).toBeOnTheScreen();
    expect(
      screen.getByDisplayValue('Este es mi perfil de prueba😀'),
    ).toBeOnTheScreen();
  });

  it('filtra el catálogo completo con el buscador', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    await fireEvent.changeText(
      screen.getByPlaceholderText('Buscar emoji…'),
      'fire',
    );

    await waitFor(() =>
      expect(screen.getByRole('button', {name: 'Emoji 🔥'})).toBeOnTheScreen(),
    );
  });

  it('indica cuando la búsqueda no encuentra emojis', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    await fireEvent.changeText(
      screen.getByPlaceholderText('Buscar emoji…'),
      'no-existe',
    );

    await waitFor(() =>
      expect(screen.getByText('No se encontraron emojis')).toBeOnTheScreen(),
    );
  });

  it('busca emojis por términos en español sin acentos', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));
    await fireEvent.changeText(
      screen.getByPlaceholderText('Buscar emoji…'),
      'sonrisa',
    );

    await waitFor(() =>
      expect(screen.getByRole('button', {name: 'Emoji 😀'})).toBeOnTheScreen(),
    );
  });

  it('muestra categorías del catálogo completo', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    await user.press(screen.getByRole('button', {name: 'Insertar emoji'}));

    await user.press(
      screen.getByRole('button', {name: 'Categoría Animales y naturaleza'}),
    );
    expect(screen.getByRole('button', {name: 'Emoji 🐶'})).toBeOnTheScreen();

    for (const category of [
      'Emoticonos y emociones',
      'Personas y cuerpo',
      'Animales y naturaleza',
      'Comida y bebida',
      'Viajes y lugares',
      'Actividades',
      'Objetos',
      'Símbolos',
      'Banderas',
    ]) {
      expect(
        screen.getByRole('button', {name: `Categoría ${category}`}),
      ).toBeOnTheScreen();
    }
    // Los tonos de piel sueltos no son emojis para elegir: ya no tienen pestaña.
    expect(
      screen.queryByRole('button', {name: 'Categoría Componentes'}),
    ).toBeNull();
    expect(
      screen.queryByRole('button', {name: 'Categoría Frecuentes'}),
    ).toBeNull();
  });

  it('revierte los cambios sin guardar al cerrar', async () => {
    const user = userEvent.setup({delay: 0});
    const onClose = jest.fn();
    await renderModal(true, undefined, onClose);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    await fireEvent.changeText(
      screen.getByDisplayValue('testuser'),
      'temporal',
    );

    await user.press(screen.getByRole('button', {name: 'Cerrar perfil'}));
    expect(onClose).toHaveBeenCalled();
    expect(screen.queryByDisplayValue('temporal')).toBeNull();
    expect(screen.getAllByText('testuser').length).toBeGreaterThan(0);
  });

  it('pide confirmación antes de cerrar sesión', async () => {
    const onLogout = jest.fn();
    const user = userEvent.setup({delay: 0});
    await renderModal(true, onLogout);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());

    await user.press(screen.getByRole('button', {name: 'Cerrar sesión'}));
    expect(onLogout).not.toHaveBeenCalled();
    expect(
      screen.getByRole('button', {name: 'Confirmar cierre de sesión'}),
    ).toBeOnTheScreen();

    await user.press(
      screen.getByRole('button', {name: 'Confirmar cierre de sesión'}),
    );
    expect(onLogout).toHaveBeenCalledTimes(1);
  });

  it('abre la foto ampliada con opciones al tocar el avatar', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(
      screen.getByRole('button', {name: 'Ver imagen de perfil'}),
    );
    expect(
      screen.getByTestId('profile-avatar-preview-image'),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Reemplazar foto de perfil'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Eliminar foto de perfil'}),
    ).toBeDisabled();
  });

  it('muestra Ver foto y oscurece el avatar al pasar el cursor', async () => {
    await renderModal(true);
    const avatar = await screen.findByRole('button', {
      name: 'Ver imagen de perfil',
    });

    await fireEvent(avatar, 'hoverIn');
    expect(screen.getByText('Ver foto')).toBeOnTheScreen();
    expect(
      StyleSheet.flatten(
        screen.getByTestId('profile-avatar-hover-overlay').props.style,
      ),
    ).toMatchObject({backgroundColor: 'rgba(0, 0, 0, 0.6)'});
    expect(StyleSheet.flatten(avatar.props.style).overflow).toBeUndefined();
    expect(
      within(screen.getByTestId('profile-avatar-container')).getByTestId(
        'profile-state-indicator',
      ),
    ).toBeOnTheScreen();
    await fireEvent(avatar, 'hoverOut');
    expect(screen.queryByText('Ver foto')).toBeNull();
  });

  it('ubica el cierre en una cabecera fija antes del scroll', async () => {
    await renderModal(true);
    const header = screen.getByTestId('profile-modal-header');
    expect(
      within(header).getByRole('button', {name: 'Cerrar perfil'}),
    ).toBeOnTheScreen();
    expect(
      StyleSheet.flatten(
        screen.getByRole('button', {name: 'Cerrar perfil'}).props.style,
      ).position,
    ).not.toBe('absolute');
  });

  it('cancela el color provisional y descarta el confirmado si cierra sin guardar el perfil', async () => {
    const user = userEvent.setup({delay: 0});
    const profile = {
      profileId: 'profile-1',
      username: 'mateo',
      alias: 'Mateo',
      email: 'mateo@example.com',
      description: '',
      photo: '',
      createdAt: '2026-01-01',
      statusText: '',
      state: 'online' as const,
      fallbackColor: '#5865F2',
    };
    const repository: UserProfileRepository = {
      getUserProfile: jest.fn().mockResolvedValue(profile),
      updateUserProfile: jest.fn(),
    };
    function Harness() {
      const [visible, setVisible] = React.useState(true);
      const vm = useUserProfileViewModel(repository);
      const {loadProfile} = vm;
      React.useEffect(() => {
        void loadProfile();
      }, [loadProfile]);
      return (
        <ToastProvider>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Reabrir"
            onPress={() => setVisible(true)}>
            <NativeText>Reabrir</NativeText>
          </Pressable>
          <UserProfileModal
            viewModel={vm}
            visible={visible}
            onClose={() => setVisible(false)}
          />
        </ToastProvider>
      );
    }

    await render(<Harness />);
    await screen.findByText('mateo@example.com');
    await user.press(
      screen.getByRole('button', {name: 'Elegir color del avatar'}),
    );
    expect(
      within(screen.getByTestId('user-profile-modal')).getByTestId(
        'profile-color-dialog-card',
      ),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Elegir color del avatar'}),
    ).toHaveProp('accessibilityState', {expanded: true});
    expect(
      StyleSheet.flatten(
        screen.getByTestId('profile-color-dialog-card').props.style,
      ),
    ).toMatchObject({backgroundColor: colors.card});
    expect(screen.queryByTestId('profile-color-picker')).toBeNull();
    await user.press(
      screen.getByRole('button', {name: 'Elegir color de prueba'}),
    );
    await user.press(screen.getByRole('button', {name: 'Cancelar color'}));
    expect(
      StyleSheet.flatten(
        screen.getByTestId('profile-color-swatch').props.style,
      ),
    ).toMatchObject({backgroundColor: '#5865F2'});
    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();

    await user.press(
      screen.getByRole('button', {name: 'Elegir color del avatar'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Elegir color de prueba'}),
    );
    await user.press(screen.getByRole('button', {name: 'Confirmar color'}));
    expect(
      StyleSheet.flatten(
        screen.getByTestId('profile-color-swatch').props.style,
      ),
    ).toMatchObject({backgroundColor: '#F23030'});
    expect(screen.getByRole('button', {name: 'Guardar cambios'})).toBeEnabled();

    await user.press(screen.getByRole('button', {name: 'Cerrar perfil'}));
    await user.press(screen.getByRole('button', {name: 'Reabrir'}));
    expect(
      StyleSheet.flatten(
        screen.getByTestId('profile-color-swatch').props.style,
      ),
    ).toMatchObject({backgroundColor: '#5865F2'});
    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();
    expect(repository.updateUserProfile).not.toHaveBeenCalled();
  });

  it('cierra la foto ampliada al tocar fuera de la imagen', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await user.press(
      screen.getByRole('button', {name: 'Ver imagen de perfil'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Imagen de perfil ampliada'}),
    );
    expect(
      screen.getByTestId('profile-avatar-preview-image'),
    ).toBeOnTheScreen();
    await user.press(screen.getByTestId('profile-avatar-preview-content'));

    expect(screen.queryByTestId('profile-avatar-preview-image')).toBeNull();
  });

  it('vuelve al perfil desde la imagen ampliada', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    await act(async () => {
      await user.press(
        screen.getByRole('button', {name: 'Ver imagen de perfil'}),
      );
    });
    expect(
      screen.getByTestId('profile-avatar-preview-image'),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Reemplazar foto de perfil'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Eliminar foto de perfil'}),
    ).toBeDisabled();

    expect(screen.queryByText('Volver')).toBeNull();
    expect(
      StyleSheet.flatten(
        screen.getByRole('button', {name: 'Volver al perfil'}).props.style,
      ),
    ).toMatchObject({
      width: 'auto',
      paddingHorizontal: spacing.sm,
      minWidth: 44,
    });
    await user.press(screen.getByRole('button', {name: 'Volver al perfil'}));
    await waitFor(() =>
      expect(screen.queryByTestId('profile-avatar-preview-image')).toBeNull(),
    );
    expect(screen.getByText('Descripción')).toBeOnTheScreen();
  });

  it('muestra la foto completa sobre el perfil desenfocado y conserva el fallback', async () => {
    const user = userEvent.setup({delay: 0});
    const photo = 'https://storage.example/avatar';
    await renderModal(true, undefined, jest.fn(), false, true, photo);

    await act(async () => {
      await user.press(
        screen.getByRole('button', {name: 'Ver imagen de perfil'}),
      );
    });

    const image = screen.getByTestId('profile-avatar-preview-image');
    expect(image.props.source).toEqual({uri: photo});
    expect(image.props.resizeMode).toBe('contain');
    expect(StyleSheet.flatten(image.props.style)).not.toHaveProperty(
      'borderRadius',
    );
    expect(
      screen.getByTestId('profile-avatar-preview-backdrop-blur'),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('profile-avatar-preview-backdrop').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: 'rgba(0, 0, 0, 0.15)'}),
      ]),
    );

    await act(async () => {
      fireEvent(image, 'error');
    });
    const fallback = screen.getByTestId('profile-avatar-preview-image');
    expect(fallback.props.source).toBeUndefined();
    expect(within(fallback).getByText('T')).toBeOnTheScreen();
  });

  it('muestra el selector de estado con opciones seleccionables', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getAllByText('En línea').length).toBeGreaterThan(0),
    );
    expect(screen.getByText('Disponibilidad')).toBeOnTheScreen();
    expect(screen.getByTestId('selected-availability-dot').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#3FB980'}),
      ]),
    );
    const availabilitySurface = screen.getByTestId(
      'availability-field-surface',
    );
    const availabilityButton = screen.getByRole('button', {
      name: 'Cambiar disponibilidad',
    });
    expect(availabilitySurface.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 1,
          borderColor: '#2A2C36',
        }),
      ]),
    );

    await user.press(availabilityButton);

    expect(availabilitySurface.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderColor: '#2DD4A8',
        }),
      ]),
    );

    for (const [label, color] of [
      ['Ausente', '#F5A524'],
      ['No molestar', '#F2495C'],
      ['Invisible', '#4B5364'],
    ] as const) {
      expect(
        within(
          screen.getByRole('button', {name: `Disponibilidad ${label}`}),
        ).getByTestId(
          `availability-dot-${label.toLowerCase().replace(/\s/g, '-')}`,
        ).props.style,
      ).toEqual(
        expect.arrayContaining([
          expect.objectContaining({backgroundColor: color}),
        ]),
      );
    }
  });

  it('cambia la disponibilidad al elegir una opción', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() =>
      expect(screen.getAllByText('En línea').length).toBeGreaterThan(0),
    );

    await user.press(
      screen.getByRole('button', {name: 'Cambiar disponibilidad'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Disponibilidad Ausente'}),
    );
    expect(screen.getAllByText('Ausente').length).toBeGreaterThan(0);
  });

  it('conserva No molestar como disponibilidad y muestra el indicador rojo', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true, undefined, jest.fn(), true);
    await waitFor(() =>
      expect(screen.getByText('Disponibilidad')).toBeOnTheScreen(),
    );

    await user.press(
      screen.getByRole('button', {name: 'Cambiar disponibilidad'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Disponibilidad No molestar'}),
    );
    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));

    expect(screen.getAllByText('No molestar').length).toBeGreaterThan(0);
    expect(screen.getByTestId('profile-state-indicator').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#F2495C'}),
      ]),
    );
    expect(
      screen.getByTestId('profile-footer-state-indicator').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#F2495C'}),
      ]),
    );
    expect(
      within(screen.getByTestId('profile-footer-status-row')).getByTestId(
        'footer-state-text',
      ),
    ).toHaveTextContent('No molestar');
  });

  it('refleja en el perfil la disponibilidad guardada', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true, undefined, jest.fn(), true);
    await waitFor(() =>
      expect(screen.getAllByText('En línea').length).toBeGreaterThan(0),
    );

    await user.press(
      screen.getByRole('button', {name: 'Cambiar disponibilidad'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Disponibilidad Ausente'}),
    );
    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));

    expect(screen.getByText('Disponibilidad')).toBeOnTheScreen();
    expect(screen.getAllByText('Ausente').length).toBeGreaterThan(0);
  });

  it('limita y guarda el estado personalizado en el perfil y el pie de Home', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true, undefined, jest.fn(), true);
    expect(screen.queryByText('0/64')).toBeNull();

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );

    const statusInput = screen.getByTestId('profile-custom-status-input');
    expect(statusInput.props.placeholder).toBe('¿Qué estás haciendo?');
    expect(statusInput.props.maxLength).toBe(64);
    expect(screen.getByText('0/64')).toBeOnTheScreen();

    await fireEvent.changeText(statusInput, 'a'.repeat(65));

    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );

    await waitFor(() =>
      expect(
        screen.getByTestId('profile-custom-status-text'),
      ).toHaveTextContent('a'.repeat(64)),
    );

    expect(screen.queryByText('64/64')).toBeNull();
    expect(
      screen.getByTestId('profile-custom-status-surface').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#14151B'}),
      ]),
    );
    expect(
      within(screen.getByRole('button', {name: 'Abrir perfil'})).getByText(
        'a'.repeat(64),
      ),
    ).toBeOnTheScreen();
  });

  it('resalta en verde el borde del campo mientras se edita el estado', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    const fieldSlot = screen.getByTestId('profile-custom-status-field-slot');
    const reservedSlotStyle = fieldSlot.props.style;
    expect(reservedSlotStyle.height).toBe(100);
    expect(
      screen.getByTestId('profile-custom-status-surface').props.style,
    ).toEqual(expect.arrayContaining([expect.objectContaining({height: 52})]));
    expect(
      within(
        screen.getByTestId('profile-custom-status-editor-header'),
      ).getByText('Estado personalizado'),
    ).toBeOnTheScreen();

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );

    expect(
      screen.getByTestId('profile-custom-status-field-slot').props.style,
    ).toEqual(reservedSlotStyle);
    expect(
      screen.getByTestId('profile-custom-status-input-surface').props.style,
    ).toEqual(expect.arrayContaining([expect.objectContaining({height: 52})]));
    expect(screen.getAllByText('Estado personalizado')).toHaveLength(1);
    const editorHeader = screen.getByTestId(
      'profile-custom-status-editor-header',
    );
    expect(
      within(editorHeader).getByText('Estado personalizado'),
    ).toBeOnTheScreen();
    expect(
      within(editorHeader).getByRole('button', {
        name: 'Insertar emoji en el estado',
      }),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('profile-custom-status-counter-slot'),
    ).toHaveTextContent('0/64');

    expect(
      screen.getByTestId('profile-custom-status-input-surface').props.style,
    ).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#2DD4A8'}),
      ]),
    );
  });

  it('colorea el anillo de la foto según la disponibilidad elegida', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await user.press(
      screen.getByRole('button', {name: 'Cambiar disponibilidad'}),
    );
    await user.press(
      screen.getByRole('button', {name: 'Disponibilidad Ausente'}),
    );
    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));

    expect(screen.getByTestId('profile-avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#F5A524'}),
      ]),
    );
  });

  it('borra inmediatamente el estado personalizado al guardar un valor vacío', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true, undefined, jest.fn(), true);

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Disponible para colaborar',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );
    await waitFor(() =>
      expect(
        screen.getByTestId('profile-custom-status-text'),
      ).toHaveTextContent('Disponible para colaborar'),
    );

    await user.press(
      screen.getByRole('button', {
        name: 'Mostrar acciones del estado personalizado',
      }),
    );
    await user.press(
      screen.getByRole('button', {name: 'Eliminar estado personalizado'}),
    );

    expect(screen.getByTestId('profile-custom-status-text')).toHaveTextContent(
      '¿Qué estás haciendo?',
    );
    expect(
      within(screen.getByRole('button', {name: 'Abrir perfil'})).queryByText(
        'Disponible para colaborar',
      ),
    ).toBeNull();
  });

  it('deshabilita Guardar cuando no hay cambios', async () => {
    await renderModal(true);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());
    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();
  });

  it('habilita Guardar al guardar el estado personalizado sin guardar el perfil', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());
    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Disponible para colaborar',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );

    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeEnabled(),
    );
  });

  it('deshabilita Guardar después de guardar el perfil con el estado personalizado', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Disponible para colaborar',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );
    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeEnabled(),
    );

    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));
    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeDisabled(),
    );
  });

  it('revierte el estado personalizado al cerrar sin guardar el perfil', async () => {
    const user = userEvent.setup({delay: 0});
    const onClose = jest.fn();
    await renderModal(true, undefined, onClose);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());

    await user.press(
      screen.getByRole('button', {name: 'Agregar estado personalizado'}),
    );
    await fireEvent.changeText(
      screen.getByTestId('profile-custom-status-input'),
      'Disponible para colaborar',
    );
    await user.press(
      screen.getByRole('button', {name: 'Guardar estado personalizado'}),
    );
    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeEnabled(),
    );

    await user.press(screen.getByRole('button', {name: 'Cerrar perfil'}));
    expect(onClose).toHaveBeenCalled();

    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeDisabled(),
    );
  });

  it('guarda el alias editado al presionar Guardar', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true, undefined, jest.fn(), true);
    await waitFor(() =>
      expect(screen.getByText('Descripción')).toBeOnTheScreen(),
    );

    expect(
      screen.getByRole('button', {name: 'Guardar cambios'}),
    ).toBeDisabled();

    await user.press(screen.getByRole('button', {name: 'Editar Alias'}));
    const aliasInput = screen.getByTestId('profile-field-alias-input');
    expect(aliasInput.props.maxLength).toBe(22);
    expect(aliasInput.props.placeholder).toBe('Tu nombre para mostrar');
    await fireEvent.changeText(aliasInput, 'x'.repeat(23));
    expect(screen.getByText('22/22')).toBeOnTheScreen();
    expect(
      screen.getByTestId('profile-field-alias-input').props.value,
    ).toHaveLength(22);
    await fireEvent.changeText(
      screen.getByTestId('profile-field-alias-input'),
      'nuevonombre',
    );

    await waitFor(() =>
      expect(
        screen.getByRole('button', {name: 'Guardar cambios'}),
      ).toBeEnabled(),
    );
    expect(screen.getByText('11/22')).toBeOnTheScreen();

    await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));
    await waitFor(() =>
      expect(screen.getAllByText('nuevonombre').length).toBeGreaterThan(0),
    );
    expect(
      within(screen.getByRole('button', {name: 'Abrir perfil'})).getByText(
        'nuevonombre',
      ),
    ).toBeOnTheScreen();
    // El username de la cabecera no cambia: el alias es un apodo aparte.
    expect(screen.getAllByText('testuser').length).toBeGreaterThan(0);
  });

  it('limita la descripción y cuenta hasta 2000 caracteres', async () => {
    const user = userEvent.setup({delay: 0});
    await renderModal(true);

    await user.press(screen.getByRole('button', {name: 'Editar Descripción'}));
    const descriptionInput = screen.getByTestId(
      'profile-field-description-input',
    );
    expect(descriptionInput.props.maxLength).toBe(2000);
    expect(descriptionInput.props.placeholder).toBe(
      'Contale algo a los demás sobre vos',
    );
    expect(screen.getByText('27/2000')).toBeOnTheScreen();
    await fireEvent.changeText(descriptionInput, 'd'.repeat(2001));

    expect(screen.getByText('2000/2000')).toBeOnTheScreen();
    expect(
      screen.getByTestId('profile-field-description-input').props.value,
    ).toHaveLength(2000);
  });
  it('no muestra el botón de cambiar contraseña', async () => {
    await renderModal(true);
    expect(screen.queryByText('Cambiar contraseña')).toBeNull();
  });

  it('muestra el botón de cerrar (X) en la esquina superior derecha', async () => {
    await renderModal(true);
    await waitFor(() => expect(screen.getByText('✕')).toBeOnTheScreen());
  });

  it('muestra Guardar y Cerrar sesión en fila', async () => {
    const onLogout = jest.fn();
    await renderModal(true, onLogout);
    await waitFor(() => expect(screen.getByText('Guardar')).toBeOnTheScreen());
    expect(screen.getByText('Cerrar sesión')).toBeOnTheScreen();
  });

  it('no muestra Cerrar sesión cuando onLogout es undefined', async () => {
    await renderModal(true);
    expect(screen.queryByText('Cerrar sesión')).toBeNull();
  });
});

it('permite cerrar sesión si fallan el perfil remoto y la caché local', async () => {
  const onLogout = jest.fn();
  const repository: UserProfileRepository = {
    getCompactProfile: jest
      .fn()
      .mockRejectedValue(new Error('cache unavailable')),
    getUserProfile: jest
      .fn()
      .mockRejectedValue(new Error('service unavailable')),
    updateUserProfile: jest.fn(),
  };
  function Harness() {
    const vm = useUserProfileViewModel(repository);
    const {loadProfile} = vm;
    React.useEffect(() => {
      void loadProfile();
    }, [loadProfile]);
    return (
      <ToastProvider>
        <UserProfileModal
          viewModel={vm}
          visible
          onClose={jest.fn()}
          onLogout={onLogout}
        />
      </ToastProvider>
    );
  }
  await render(<Harness />);
  await screen.findByRole('button', {name: 'Reintentar carga de perfil'});
  expect(screen.queryByRole('button', {name: 'Guardar cambios'})).toBeNull();
  const user = userEvent.setup({delay: 0});
  await user.press(screen.getByRole('button', {name: 'Cerrar sesión'}));
  await user.press(
    screen.getByRole('button', {name: 'Confirmar cierre de sesión'}),
  );
  expect(onLogout).toHaveBeenCalledTimes(1);
});

it('edita el círculo del avatar vigente desde su imagen y lo guarda con el uploadId correcto', async () => {
  const crop = {
    width: 800,
    height: 600,
    centerX: 5000,
    centerY: 5000,
    radius: 8000,
  };
  const profile = {
    profileId: 'profile-1',
    username: 'testuser',
    alias: 'Test User',
    email: 'test@example.com',
    description: '',
    photo: 'file:///avatar.webp',
    createdAt: '2024-01-01',
    statusText: '',
    state: 'online' as const,
    avatarUploadId: '11111111-1111-4111-8111-111111111111',
    avatarCrop: crop,
  };
  const repository: UserProfileRepository = {
    getUserProfile: jest.fn().mockResolvedValue(profile),
    updateUserProfile: jest.fn().mockResolvedValue(profile),
  };
  function Harness() {
    const vm = useUserProfileViewModel(repository);
    const {loadProfile} = vm;
    React.useEffect(() => {
      void loadProfile();
    }, [loadProfile]);
    return (
      <ToastProvider>
        <UserProfileModal viewModel={vm} visible onClose={jest.fn()} />
      </ToastProvider>
    );
  }
  await render(<Harness />);
  await screen.findByText('test@example.com');
  const user = userEvent.setup({delay: 0});
  await user.press(screen.getByRole('button', {name: 'Ver imagen de perfil'}));
  await user.press(
    screen.getByRole('button', {name: 'Editar recorte de foto de perfil'}),
  );
  expect(screen.getByTestId('profile-avatar-crop')).toBeOnTheScreen();
  expect(
    screen.getByTestId('user-profile-modal', {includeHiddenElements: true}),
  ).not.toBeVisible();
  expect(screen.getByTestId('user-profile-backdrop-blur')).toBeOnTheScreen();
  await user.press(screen.getByRole('button', {name: 'Cancelar recorte'}));
  expect(screen.getByTestId('user-profile-modal')).toBeVisible();
  await user.press(screen.getByRole('button', {name: 'Ver imagen de perfil'}));
  await user.press(
    screen.getByRole('button', {name: 'Editar recorte de foto de perfil'}),
  );
  await user.press(screen.getByRole('button', {name: 'Acercar'}));
  await user.press(screen.getByRole('button', {name: 'Recortar'}));
  expect(screen.queryByTestId('profile-avatar-crop')).toBeNull();
  expect(screen.getByTestId('user-profile-modal')).toBeVisible();
  await user.press(screen.getByRole('button', {name: 'Guardar cambios'}));
  await waitFor(() =>
    expect(repository.updateUserProfile).toHaveBeenCalledWith(
      expect.objectContaining({
        avatarCrop: {
          ...crop,
          radius: Math.round(crop.radius / 1.2),
          uploadId: profile.avatarUploadId,
        },
      }),
    ),
  );
});

it('informa una imagen inválida sin abrir el recorte ni habilitar la carga', async () => {
  const uploadAvatar = jest.fn();
  const blob = new Blob(['archivo sin firma de imagen']);
  const validateAvatarSelection = jest.fn(
    async () => 'unsupported-format' as const,
  );
  jest.mocked(pickAvatarImage).mockImplementationOnce(async validate => {
    const reason = await validate?.({blob, mimeType: 'image/png'});
    if (!reason) throw new Error('El selector debía recibir el validador.');
    return {ok: false, reason};
  });
  await renderModal(true, undefined, jest.fn(), false, true, '', repository => {
    repository.validateAvatarSelection = validateAvatarSelection;
    repository.uploadAvatar = uploadAvatar;
  });

  await fireEvent.press(
    screen.getByRole('button', {name: 'Ver imagen de perfil'}),
  );
  await fireEvent.press(
    screen.getByRole('button', {name: 'Reemplazar foto de perfil'}),
  );

  expect(
    await screen.findByText('Elegí una imagen PNG, JPG o WEBP válida.'),
  ).toBeOnTheScreen();
  // El error se muestra en el toast del modal; el global quedaría detrás
  // del Modal de React Native.
  expect(screen.getByTestId('profile-modal-error-toast')).toBeOnTheScreen();
  expect(screen.queryByTestId('profile-error-toast')).toBeNull();
  expect(screen.queryByTestId('profile-avatar-crop')).toBeNull();
  expect(screen.getByRole('button', {name: 'Guardar cambios'})).toBeDisabled();
  expect(validateAvatarSelection).toHaveBeenCalledWith({
    blob,
    mimeType: 'image/png',
  });
  expect(uploadAvatar).not.toHaveBeenCalled();
});

it('permite cerrar durante la carga y muestra el error si falla el PUT', async () => {
  const onClose = jest.fn();
  let rejectUpload!: (reason: Error) => void;
  const uploadAvatar = jest.fn(
    () =>
      new Promise<void>((_, reject) => {
        rejectUpload = reject;
      }),
  );
  jest.mocked(pickAvatarImage).mockResolvedValueOnce({
    ok: true,
    image: {
      uri: 'file:///draft.png',
      mimeType: 'image/png',
      fileName: 'draft.png',
      blob: new Blob(['image']),
    },
  });
  await renderModal(true, undefined, onClose, false, true, '', repository => {
    repository.uploadAvatar = uploadAvatar;
  });
  await fireEvent.press(
    screen.getByRole('button', {name: 'Ver imagen de perfil'}),
  );
  await fireEvent.press(
    screen.getByRole('button', {name: 'Reemplazar foto de perfil'}),
  );
  const save = await screen.findByRole('button', {name: 'Guardar cambios'});
  await waitFor(() => expect(save).toBeEnabled());
  await fireEvent.press(save);

  expect(screen.queryByText(/Puede tardar unos minutos/)).toBeNull();
  expect(save).toBeDisabled();
  expect(uploadAvatar).toHaveBeenCalledTimes(1);
  await fireEvent.press(screen.getByRole('button', {name: 'Cerrar perfil'}));
  expect(onClose).toHaveBeenCalledTimes(1);

  await act(async () => {
    rejectUpload(new Error('fallo de red'));
  });
  expect(screen.getByText(/No se pudo actualizar el avatar/)).toBeOnTheScreen();
});

it('reacciona a la TN propia en el modal y la proyeccion compacta', async () => {
  const profile = {
    profileId: 'id',
    username: 'testuser',
    alias: 'Testuser',
    email: 'test@example.com',
    description: '',
    photo: 'https://images.example/original',
    statusText: '',
    createdAt: '2024-01-01',
    state: 'online' as const,
  };
  const repository = {
    getUserProfile: jest.fn().mockResolvedValue(profile),
    updateUserProfile: jest.fn(),
  };
  const thumbnail = signal<CachedThumbnail | null>(null);
  const publicProfiles = {
    summaryFor: () => ({thumbnail}),
  } as unknown as PublicProfileRepository;

  function OpenProfile() {
    const {viewModel, compactProfile} = useProfile();
    return (
      <>
        <UserProfileModal viewModel={viewModel} visible onClose={jest.fn()} />
        <NativeText testID="compact-photo">
          {compactProfile.data?.photo}
        </NativeText>
      </>
    );
  }

  await render(
    <ToastProvider>
      <ProfileProvider repository={repository} publicProfiles={publicProfiles}>
        <OpenProfile />
      </ProfileProvider>
    </ToastProvider>,
  );
  expect(
    (await screen.findByTestId('profile-avatar-image')).props.source.uri,
  ).toBe(profile.photo);
  await act(async () => {
    thumbnail.value = {
      avatarUploadId: 'new-upload',
      avatarCrop: null,
      fallbackColor: '#123456',
      thumbnailUri: 'https://images.example/updated-tn',
    };
  });
  expect(screen.getByTestId('profile-avatar-image').props.source.uri).toBe(
    'https://images.example/updated-tn',
  );
  expect(screen.getByTestId('compact-photo')).toHaveTextContent(
    'https://images.example/updated-tn',
  );
  expect(repository.getUserProfile).toHaveBeenCalledTimes(1);
});
