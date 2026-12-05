import React from 'react';
import type {ComponentProps} from 'react';
import {Platform} from 'react-native';
import {fireEvent, render, screen} from '@testing-library/react-native';
import {minTouchTarget} from '@discordia/design-system';

import type {ServerDetail} from '../model/ServerModel';
import {
  ChannelSidebar,
  COMPACT_ACTION_HIT_SLOP,
  COMPACT_ACTION_SIZE,
} from '../view/ChannelSidebar';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';

const server: ServerDetail = {
  id: 'server-1',
  label: 'DC',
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
        {id: 'welcome', name: 'bienvenida', kind: 'announcement', index: 0},
        {id: 'frontend', name: 'frontend', kind: 'text', index: 1},
      ],
    },
  ],
};

/**
 * El reveal por hover de las acciones de fila solo existe en web, así que estos
 * tests corren con `Platform.OS` forzado a `'web'`. El preset de jest corre en
 * native, donde las acciones están siempre visibles por diseño.
 */
function asWeb() {
  Object.defineProperty(Platform, 'OS', {value: 'web', configurable: true});
}

function asNative() {
  Object.defineProperty(Platform, 'OS', {value: 'ios', configurable: true});
}

afterEach(asNative);

function renderSidebar(
  overrides: Partial<ComponentProps<typeof ChannelSidebar>> = {},
) {
  return render(
    <ProfileProvider repository={null}>
      <ChannelSidebar
        server={server}
        activeChannelId="frontend"
        onSelectChannel={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
        {...overrides}
      />
    </ProfileProvider>,
  );
}

describe('ChannelSidebar', () => {
  it('oculta la barra nativa en la lista de canales', async () => {
    await renderSidebar();

    expect(
      screen.getByTestId('channel-list').props.showsVerticalScrollIndicator,
    ).toBe(false);
  });

  it('expande y pliega categorías de canales', async () => {
    await renderSidebar();

    const category = screen.getByRole('button', {name: 'Categoría General'});
    expect(category.props.accessibilityState.expanded).toBe(true);
    expect(category).toHaveStyle({width: '100%'});
    expect(screen.getByRole('button', {name: 'Canal frontend'})).toBeTruthy();

    await fireEvent.press(category);

    expect(screen.queryByRole('button', {name: 'Canal frontend'})).toBeNull();
    expect(category.props.accessibilityState.expanded).toBe(false);

    await fireEvent.press(category);
    expect(screen.getByRole('button', {name: 'Canal frontend'})).toBeTruthy();
  });

  it('selecciona canales y expone el estado del canal activo', async () => {
    const onSelectChannel = jest.fn();
    await renderSidebar({onSelectChannel});

    const channel = screen.getByRole('button', {name: 'Canal frontend'});
    expect(channel.props.accessibilityState.selected).toBe(true);
    // La fila ocupa todo el ancho y la zona que selecciona el canal crece hasta
    // llenar el resto, porque las acciones de editar/eliminar son hermanas suyas.
    expect(screen.getByTestId('channel-row-frontend')).toHaveStyle({
      width: '100%',
    });
    expect(channel).toHaveStyle({flex: 1});

    await fireEvent.press(channel);

    expect(onSelectChannel).toHaveBeenCalledWith('frontend');
  });

  it('destaca los canales con mensajes sin leer', async () => {
    await renderSidebar({
      server: {
        ...server,
        categories: [
          {
            id: 'general',
            title: 'General',
            index: 0,
            channels: [
              {
                id: 'welcome',
                name: 'bienvenida',
                kind: 'announcement',
                index: 0,
                hasUnread: true,
              },
              {id: 'frontend', name: 'frontend', kind: 'text', index: 1},
            ],
          },
        ],
      },
    });

    expect(
      screen.getByRole('button', {
        name: 'Canal bienvenida, con mensajes sin leer',
      }),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('channel-unread-welcome')).toBeOnTheScreen();
    expect(screen.getByText('bienvenida')).toHaveStyle({fontWeight: '700'});
    expect(screen.queryByTestId('channel-unread-frontend')).toBeNull();
  });

  it('dibuja categorías y canales en orden de índice', async () => {
    const indexedServer: ServerDetail = {
      ...server,
      categories: [
        {
          id: 'custom',
          title: 'Desarrollo',
          index: 1,
          channels: [
            {id: 'second', name: 'segundo', kind: 'text', index: 1},
            {id: 'first', name: 'primero', kind: 'text', index: 0},
          ],
        },
        {
          id: 'default',
          title: 'Sin categoría',
          index: 0,
          channels: [
            {id: 'unassigned', name: 'sin categoría', kind: 'text', index: 0},
          ],
        },
      ],
    };
    await renderSidebar({server: indexedServer});

    expect(
      screen
        .getAllByRole('button')
        .filter(button =>
          String(button.props.accessibilityLabel).startsWith('Categoría '),
        )
        .map(button => button.props.accessibilityLabel),
    ).toEqual(['Categoría Desarrollo']);
    expect(
      screen
        .getAllByRole('button')
        .filter(button =>
          String(button.props.accessibilityLabel).startsWith('Canal '),
        )
        .map(button => button.props.accessibilityLabel),
    ).toEqual(['Canal sin categoría', 'Canal primero', 'Canal segundo']);
  });

  it('muestra una categoría local vacía después de la categoría predeterminada', async () => {
    const serverWithLocalCategory: ServerDetail = {
      ...server,
      categories: [
        {
          id: 'default',
          title: 'Sin categoría',
          index: 0,
          channels: [],
        },
        {
          id: 'local-1',
          title: 'Comunidad',
          index: 1,
          channels: [
            {id: 'community-channel', name: 'charla', kind: 'text', index: 0},
          ],
        },
      ],
    };
    await renderSidebar({server: serverWithLocalCategory});

    const category = screen.getByRole('button', {name: 'Categoría Comunidad'});
    expect(category.props.accessibilityState.expanded).toBe(true);
    expect(
      screen.getByRole('button', {name: 'Canal charla'}),
    ).toBeOnTheScreen();

    await fireEvent.press(category);

    expect(category.props.accessibilityState.expanded).toBe(false);
    expect(screen.queryByRole('button', {name: 'Canal charla'})).toBeNull();
  });

  it('crea un canal dentro de la categoría al tocar el "+"', async () => {
    const onCreateChannel = jest.fn();
    await renderSidebar({onCreateChannel});

    // El botón solo aparece al hacer hover en la categoría (web); en native
    // está siempre visible.
    const categoryHeader = screen.getByRole('button', {
      name: 'Categoría General',
    });
    await fireEvent(categoryHeader, 'mouseEnter');
    await Promise.resolve();

    const addButton = screen.getByRole('button', {
      name: 'Crear canal en General',
    });
    expect(addButton).toBeOnTheScreen();

    await fireEvent.press(addButton);

    expect(onCreateChannel).toHaveBeenCalledWith('general');
  });

  it('oculta el botón de crear canal por categoría cuando no se pasa el handler', async () => {
    await renderSidebar();

    expect(
      screen.queryByRole('button', {name: 'Crear canal en General'}),
    ).toBeNull();
  });

  it('revela las acciones de canal con hover cuando no es compacto', async () => {
    asWeb();
    await renderSidebar({onOpenChannelSettings: jest.fn()});

    expect(screen.getByTestId('channel-actions-frontend')).toHaveStyle({
      opacity: 0,
    });

    // El hover se escucha en la fila, que ahora contiene el Pressable del canal
    // y las acciones como hermanas.
    await fireEvent(screen.getByTestId('channel-row-frontend'), 'mouseEnter');

    expect(screen.getByTestId('channel-actions-frontend')).toHaveStyle({
      opacity: 1,
    });
  });

  it('revela las acciones de categoría con hover cuando no es compacto', async () => {
    asWeb();
    await renderSidebar({
      onEditCategory: jest.fn(),
      onDeleteCategory: jest.fn(),
    });

    expect(screen.getByTestId('category-actions-general')).toHaveStyle({
      opacity: 0,
    });

    // El hover se escucha en la fila del encabezado, que contiene las acciones.
    await fireEvent(
      screen.getByTestId('category-header-row-general'),
      'mouseEnter',
    );

    expect(screen.getByTestId('category-actions-general')).toHaveStyle({
      opacity: 1,
    });
  });

  it('deja las acciones visibles en táctil aunque no sea compacto', async () => {
    // Tablet grande: no compacto y sin hover, así que gatearlas por hover las
    // volvería inalcanzables.
    await renderSidebar({
      onOpenChannelSettings: jest.fn(),
      onEditCategory: jest.fn(),
      onDeleteCategory: jest.fn(),
    });

    expect(screen.getByTestId('channel-actions-frontend')).toHaveStyle({
      opacity: 1,
    });
    expect(screen.getByTestId('category-actions-general')).toHaveStyle({
      opacity: 1,
    });
  });

  it('deja editar y eliminar categoría siempre visibles en compacto', async () => {
    await renderSidebar({
      compact: true,
      onEditCategory: jest.fn(),
      onDeleteCategory: jest.fn(),
    });

    // Sin hover: en táctil el reveal por hover nunca se dispara.
    expect(screen.getByTestId('category-actions-general')).toHaveStyle({
      opacity: 1,
    });
  });

  it('abre la configuración del canal desde compacto', async () => {
    const onOpenChannelSettings = jest.fn();
    await renderSidebar({compact: true, onOpenChannelSettings});

    // Sin hover: en táctil el reveal por hover nunca se dispara.
    const actions = screen.getByTestId('channel-actions-frontend');
    expect(actions).toHaveStyle({opacity: 1});

    await fireEvent.press(
      screen.getByRole('button', {name: 'Configurar canal frontend'}),
    );

    expect(onOpenChannelSettings).toHaveBeenCalledWith({
      id: 'frontend',
      name: 'frontend',
      kind: 'text',
    });
  });

  it('no renderiza acciones de canal sin los handlers', async () => {
    await renderSidebar({compact: true});

    expect(screen.queryByTestId('channel-actions-frontend')).toBeNull();
  });

  it('achica las acciones de canal y categoría en compacto sin achicar el táctil', async () => {
    await renderSidebar({
      compact: true,
      onOpenChannelSettings: jest.fn(),
      onEditCategory: jest.fn(),
      onDeleteCategory: jest.fn(),
    });

    for (const label of [
      'Configurar canal frontend',
      'Editar categoría General',
      'Eliminar categoría General',
    ]) {
      expect(screen.getByRole('button', {name: label})).toHaveStyle({
        width: COMPACT_ACTION_SIZE,
        height: COMPACT_ACTION_SIZE,
      });
      // La caja chica se compensa con hitSlop para mantener 44px de área táctil.
      expect(screen.getByRole('button', {name: label}).props.hitSlop).toBe(
        COMPACT_ACTION_HIT_SLOP,
      );
    }
  });

  it('mantiene las acciones de canal y categoría a 44px fuera de compacto', async () => {
    await renderSidebar({
      onOpenChannelSettings: jest.fn(),
      onEditCategory: jest.fn(),
      onDeleteCategory: jest.fn(),
    });

    for (const label of [
      'Configurar canal frontend',
      'Editar categoría General',
      'Eliminar categoría General',
    ]) {
      expect(screen.getByRole('button', {name: label})).toHaveStyle({
        width: minTouchTarget,
        height: minTouchTarget,
      });
    }
  });

  const openActions = async () => {
    await fireEvent.press(
      screen.getByRole('button', {name: 'Opciones de Devs Club'}),
    );
  };

  it('despliega y pliega las opciones del servidor', async () => {
    await renderSidebar({onCreateChannel: jest.fn()});

    expect(screen.queryByRole('button', {name: 'Crear canal'})).toBeNull();

    await openActions();
    expect(screen.getByRole('button', {name: 'Crear canal'})).toBeTruthy();

    await openActions();
    expect(screen.queryByRole('button', {name: 'Crear canal'})).toBeNull();
  });

  it('muestra las opciones como popup y las cierra al tocar afuera', async () => {
    await renderSidebar({onCreateChannel: jest.fn()});

    const channelList = screen.getByTestId('channel-list');
    const originalStyle = channelList.props.style;

    await openActions();

    expect(
      screen.getByTestId('server-actions-popover-backdrop'),
    ).toBeOnTheScreen();
    expect(screen.getByRole('button', {name: 'Crear canal'})).toBeOnTheScreen();
    expect(screen.getByTestId('channel-list').props.style).toBe(originalStyle);

    await fireEvent.press(
      screen.getByTestId('server-actions-popover-backdrop'),
    );

    expect(screen.queryByRole('button', {name: 'Crear canal'})).toBeNull();
    expect(screen.getByTestId('channel-list')).toBeOnTheScreen();
  });

  it('permite abrir la creación de canales', async () => {
    const onCreateChannel = jest.fn();
    await renderSidebar({onCreateChannel});

    await openActions();
    await fireEvent.press(screen.getByRole('button', {name: 'Crear canal'}));

    expect(onCreateChannel).toHaveBeenCalledTimes(1);
  });

  it('permite invitar personas al servidor', async () => {
    const onInviteToServer = jest.fn();
    await renderSidebar({onInviteToServer});

    await openActions();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Invitar personas'}),
    );

    expect(onInviteToServer).toHaveBeenCalledWith(server);
  });

  it('permite abandonar el servidor desde sus opciones', async () => {
    const onLeaveServer = jest.fn();
    await renderSidebar({onLeaveServer});

    await openActions();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Abandonar servidor'}),
    );

    expect(onLeaveServer).toHaveBeenCalledWith(server);
  });

  it('permite marcar el servidor como leído si tiene canales sin leer', async () => {
    const onMarkServerRead = jest.fn();
    await renderSidebar({
      onMarkServerRead,
      server: {
        ...server,
        categories: server.categories.map(category => ({
          ...category,
          channels: category.channels.map(channel => ({
            ...channel,
            hasUnread: channel.id === 'welcome',
          })),
        })),
      },
    });

    await openActions();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Marcar como leído'}),
    );

    expect(onMarkServerRead).toHaveBeenCalledWith('server-1');
    expect(
      screen.queryByRole('button', {name: 'Marcar como leído'}),
    ).toBeNull();
  });

  it('no ofrece marcar como leído un servidor sin canales sin leer', async () => {
    await renderSidebar({onMarkServerRead: jest.fn()});

    expect(
      screen.queryByRole('button', {name: 'Opciones de Devs Club'}),
    ).toBeNull();
  });

  it('permite abrir la creación de categorías', async () => {
    const onCreateCategory = jest.fn();
    await renderSidebar({onCreateCategory});

    await openActions();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Crear categoría'}),
    );

    expect(onCreateCategory).toHaveBeenCalledTimes(1);
  });

  it('oculta las opciones cuando no se pasan handlers', async () => {
    await renderSidebar();

    expect(
      screen.queryByRole('button', {name: 'Opciones de Devs Club'}),
    ).toBeNull();
  });

  it('abre las opciones del servidor y permite ir a ajustes', async () => {
    const onServerSettings = jest.fn();
    await renderSidebar({onServerSettings});

    expect(
      screen.queryByRole('button', {name: 'Ajustes del servidor'}),
    ).toBeNull();

    await openActions();

    const settingsOption = screen.getByRole('button', {
      name: 'Ajustes del servidor',
    });
    expect(settingsOption).toBeTruthy();

    await fireEvent.press(settingsOption);

    expect(onServerSettings).toHaveBeenCalledTimes(1);
  });

  it('no muestra opciones de editar/eliminar directamente en el popover', async () => {
    const onServerSettings = jest.fn();
    await renderSidebar({onServerSettings});

    await openActions();

    expect(screen.queryByRole('button', {name: 'Editar servidor'})).toBeNull();
    expect(
      screen.queryByRole('button', {name: 'Eliminar servidor'}),
    ).toBeNull();
  });
});

describe('ChannelSidebar menciones', () => {
  it('distingue un canal con mención sin leer del no leído normal', async () => {
    await renderSidebar({
      server: {
        ...server,
        categories: [
          {
            id: 'general',
            title: 'General',
            index: 0,
            channels: [
              {
                id: 'welcome',
                name: 'bienvenida',
                kind: 'announcement',
                index: 0,
                hasUnread: true,
                hasMention: true,
                mentionCount: 3,
              },
              {id: 'frontend', name: 'frontend', kind: 'text', index: 1},
            ],
          },
        ],
      },
    });

    expect(
      screen.getByRole('button', {
        name: 'Canal bienvenida, con 3 menciones sin leer',
      }),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('channel-mention-welcome')).toHaveTextContent(
      '3',
    );
    expect(screen.queryByTestId('channel-unread-welcome')).toBeNull();
  });
});
