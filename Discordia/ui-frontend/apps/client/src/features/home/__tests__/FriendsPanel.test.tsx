import React from 'react';
import {
  fireEvent,
  render,
  screen,
  userEvent,
} from '@testing-library/react-native';

import type {DirectMessageConversation} from '../../server/model/ServerModel';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {Store} from '../../../shared/repository/store';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {FriendsTab} from '../model/HomeModel';
import {availabilityTab} from '../model/HomeModel';
import {FriendsPanel} from '../view/FriendsPanel';
import {minTouchTarget} from '@discordia/design-system';

/**
 * Fixture con las instancias de disponibilidad: `vale` online, `fede` y
 * `agustina` en `do-not-disturb` (si el panel las colgara de EN LÍNEA o
 * AUSENTES los conteos no cerrarían), `sofia` idle y `juli` invisible
 * (`hidden`), que a los demás se les muestra desconectado.
 */
const conversations: DirectMessageConversation[] = [
  {
    id: 'vale',
    name: 'Vale Torres',
    username: 'vale',
    initials: 'VT',
    color: '#EC4899',
    state: 'online',
    lastMessagePreview: 'Dibujando',
  },
  {
    id: 'fede',
    name: 'Federico Díaz',
    username: 'fede',
    initials: 'FD',
    color: '#0EA5E9',
    state: 'do-not-disturb',
    lastMessagePreview: 'En una reunión',
  },
  {
    id: 'agustina',
    name: 'Agustina Ponce',
    username: 'agustina',
    initials: 'AP',
    color: '#F43F5E',
    state: 'do-not-disturb',
    lastMessagePreview: 'Presentando el roadmap',
  },
  {
    id: 'sofia',
    name: 'Sofía Herrera',
    username: 'sofia',
    initials: 'SH',
    color: '#EC4899',
    state: 'idle',
    lastMessagePreview: 'En una call',
  },
  {
    id: 'juli',
    name: 'Juli Gómez',
    username: 'juli',
    initials: 'JG',
    color: '#3B82F6',
    state: 'hidden',
    lastMessagePreview: 'Visto',
  },
];

async function renderPanel(
  overrides: Partial<Parameters<typeof FriendsPanel>[0]> = {},
) {
  const props = {
    directMessages: conversations,
    activeConversationId: null,
    activeTab: 'all' as FriendsTab,
    onSelectTab: jest.fn(),
    onSelectConversation: jest.fn(),
    ...overrides,
  };

  return {props, ...(await render(<FriendsPanel {...props} />))};
}

/** El `style` de la fila es una función de `pressed`, hay que evaluarla. */
function styleOf(element: {props: {style?: unknown}}) {
  const {style} = element.props;
  return typeof style === 'function'
    ? (style as (state: {pressed: boolean}) => unknown[])({pressed: false})
    : style;
}

function publicProfilesWith(
  summaries: Record<string, CachedPublicProfile>,
): PublicProfileRepository {
  const stores = new Map<string, Store<CachedPublicProfile, unknown>>();
  const summaryFor = jest.fn((username: string) => {
    let store = stores.get(username);
    if (!store) {
      store = new Store<CachedPublicProfile, unknown>();
      const summary = summaries[username];
      if (summary) store.pushValue(summary);
      stores.set(username, store);
    }
    return {store};
  });
  return {
    getCachedProfile: jest.fn(),
    summaryFor,
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
    getProfileSummary: jest.fn(),
    getProfile: jest.fn(),
    dispose: jest.fn(),
  } as unknown as PublicProfileRepository;
}

const rowOf = (name: string) =>
  screen.getByRole('button', {name: `Abrir conversación con ${name}`});

const queryRowOf = (name: string) =>
  screen.queryByRole('button', {name: `Abrir conversación con ${name}`});

describe('availabilityTab', () => {
  it('manda a busy a quien está en do-not-disturb', () => {
    expect(availabilityTab(conversations[1]!)).toBe('busy');
    expect(availabilityTab(conversations[2]!)).toBe('busy');
  });

  it('usa el state para el resto', () => {
    expect(availabilityTab(conversations[0]!)).toBe('online');
    expect(availabilityTab(conversations[3]!)).toBe('idle');
  });

  it('agrupa lo invisible con los desconectados, igual que se muestra', () => {
    expect(availabilityTab({state: 'hidden'})).toBe('offline');
    expect(availabilityTab({state: 'offline'})).toBe('offline');
  });

  it('resuelve do-not-disturb sin bandera aparte', () => {
    expect(availabilityTab({state: 'do-not-disturb'})).toBe('busy');
  });
});

describe('FriendsPanel', () => {
  it('muestra el alias, la miniatura y el estado del catálogo público', async () => {
    const summary: CachedPublicProfile = {
      username: 'vale',
      profileId: 'profile-vale',
      alias: 'Vale Remota',
      description: '',
      state: 'do-not-disturb',
      statusText: 'Dibujando',
      createdAt: '2024-01-01T00:00:00.000Z',
      fallbackColor: '#123456',
      avatarUploadId: 'upload-1',
      avatarCrop: null,
      thumbnailUri: 'blob:tn-vale',
    };
    await render(
      <ProfileProvider
        repository={null}
        publicProfiles={publicProfilesWith({vale: summary})}>
        <FriendsPanel
          directMessages={conversations}
          activeConversationId={null}
          activeTab="all"
          onSelectTab={jest.fn()}
          onSelectConversation={jest.fn()}
        />
      </ProfileProvider>,
    );

    expect(await screen.findByText('Vale Remota')).toBeOnTheScreen();
    expect(screen.getByText('Dibujando')).toBeOnTheScreen();
    expect(
      screen.getByTestId('friends-panel-avatar-vale-image').props.source,
    ).toEqual({uri: 'blob:tn-vale'});
    expect(screen.queryByText('Vale Torres')).toBeNull();
  });

  it('agrupa por disponibilidad con el conteo de cada sección', async () => {
    await renderPanel();

    expect(screen.getByText('EN LÍNEA — 1')).toBeTruthy();
    expect(screen.getByText('OCUPADOS — 2')).toBeTruthy();
    expect(screen.getByText('AUSENTES — 1')).toBeTruthy();
    expect(screen.getByText('DESCONECTADOS — 1')).toBeTruthy();
  });

  it('no duplica a los ocupados en otros grupos', async () => {
    await renderPanel();

    // Federico y Agustina están en `do-not-disturb` y caen solo en OCUPADOS:
    // si el panel los colgara de EN LÍNEA o AUSENTES, habría más filas que
    // conversaciones.
    expect(
      screen.getAllByRole('button', {name: /^Abrir conversación con /}),
    ).toHaveLength(conversations.length);
    expect(screen.getByText('EN LÍNEA — 1')).toBeTruthy();
    expect(screen.getByText('OCUPADOS — 2')).toBeTruthy();
  });

  it('omite las secciones sin conversaciones', async () => {
    await renderPanel({
      directMessages: conversations.filter(c => c.state !== 'idle'),
    });

    expect(screen.getByText('EN LÍNEA — 1')).toBeTruthy();
    expect(screen.getByText('OCUPADOS — 2')).toBeTruthy();
    expect(screen.queryByText(/AUSENTES/)).toBeNull();
  });

  it('muestra solo la sección del tab activo', async () => {
    await renderPanel({activeTab: 'busy'});

    expect(screen.getByText('OCUPADOS — 2')).toBeTruthy();
    expect(rowOf('Federico Díaz')).toBeTruthy();
    expect(rowOf('Agustina Ponce')).toBeTruthy();
    expect(screen.queryByText(/EN LÍNEA/)).toBeNull();
    expect(screen.queryByText(/AUSENTES/)).toBeNull();
  });

  it('avisa qué tab se querés filtrar', async () => {
    const {props} = await renderPanel();

    await fireEvent.press(
      screen.getByRole('tab', {name: 'Filtrar por Ausente'}),
    );

    expect(props.onSelectTab).toHaveBeenCalledWith('idle');
  });

  it('expone el tab activo como seleccionado', async () => {
    await renderPanel({activeTab: 'online'});

    expect(
      screen.getByRole('tab', {name: 'Filtrar por En línea', selected: true}),
    ).toBeTruthy();
    expect(
      screen.getByRole('tab', {name: 'Filtrar por Todos', selected: false}),
    ).toBeTruthy();
  });

  it('filtra por nombre al buscar', async () => {
    const user = userEvent.setup({delay: 0});
    await renderPanel();

    // Ojo: 'sofi' no matchea 'Sofía' por la í acentuada.
    await user.type(screen.getByTestId('friends-search'), 'herrera');

    expect(rowOf('Sofía Herrera')).toBeTruthy();
    expect(screen.queryByText(/EN LÍNEA/)).toBeNull();
    expect(screen.queryByText(/OCUPADOS/)).toBeNull();
    expect(queryRowOf('Vale Torres')).toBeNull();
  });

  it('busca sin distinguir mayúsculas y ignora los espacios', async () => {
    const user = userEvent.setup({delay: 0});
    await renderPanel();

    await user.type(screen.getByTestId('friends-search'), '  FEDE  ');

    expect(rowOf('Federico Díaz')).toBeTruthy();
    expect(screen.getByText('OCUPADOS — 1')).toBeTruthy();
  });

  it('combina la búsqueda con el tab activo', async () => {
    const user = userEvent.setup({delay: 0});
    await renderPanel({activeTab: 'idle'});

    await user.type(screen.getByTestId('friends-search'), 'Vale');

    // Vale está en línea: la búsqueda la saca igual porque el tab es Ausente.
    expect(queryRowOf('Vale Torres')).toBeNull();
    expect(
      screen.getByText(
        'Ninguna conversación coincide con la búsqueda en este filtro',
      ),
    ).toBeTruthy();
  });

  it('distingue el vacío por búsqueda del vacío por filtro', async () => {
    const user = userEvent.setup({delay: 0});
    await renderPanel();

    await user.type(screen.getByTestId('friends-search'), 'zzz');

    expect(
      screen.getByText('Ninguna conversación coincide con la búsqueda'),
    ).toBeTruthy();
  });

  it('avisa cuando el filtro no trae resultados', async () => {
    await renderPanel({activeTab: 'idle', directMessages: []});

    expect(
      screen.getByText('No hay conversaciones en este filtro'),
    ).toBeTruthy();
  });

  it('abre el DM de la fila tocada', async () => {
    const {props} = await renderPanel();

    await fireEvent.press(rowOf('Juli Gómez'));

    expect(props.onSelectConversation).toHaveBeenCalledWith('juli');
  });

  it('expone la conversación activa como seleccionada', async () => {
    await renderPanel({activeConversationId: 'vale'});

    expect(
      screen.getByRole('button', {
        name: 'Abrir conversación con Vale Torres',
        selected: true,
      }),
    ).toBeTruthy();
    expect(
      screen.getByRole('button', {
        name: 'Abrir conversación con Juli Gómez',
        selected: false,
      }),
    ).toBeTruthy();
  });

  it('pinta el punto rojo del que está ocupado', async () => {
    await renderPanel();

    expect(screen.getByTestId('friends-panel-state-fede').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#F2495C'}),
      ]),
    );
  });

  it('prioriza el estado personalizado sobre el preview del último mensaje', async () => {
    await renderPanel({
      directMessages: [
        {
          ...conversations[0]!,
          statusText: 'En una reunión',
          lastMessagePreview: 'jaja buenísimo',
        },
      ],
    });

    expect(screen.getByText('En una reunión')).toBeTruthy();
    expect(screen.queryByText('jaja buenísimo')).toBeNull();
  });

  it('cae en "Sin mensajes" cuando no hay preview ni estado', async () => {
    await renderPanel({
      directMessages: [
        {
          id: 'nuevo',
          name: 'Nuevo',
          initials: 'NU',
          color: '#888',
          state: 'online',
        },
      ],
    });

    expect(screen.getByText('Sin mensajes')).toBeTruthy();
  });

  it('no muestra el contador de no leídos', async () => {
    await renderPanel({
      directMessages: [
        {
          id: 'nico',
          name: 'Nico Salas',
          initials: 'NS',
          color: '#10B981',
          state: 'online',
          lastMessagePreview: 'subí el PR',
          unreadCount: 7,
        },
      ],
    });

    expect(rowOf('Nico Salas')).toBeTruthy();
    expect(screen.queryByText('7')).toBeNull();
  });

  it('resalta la fila con el fondo de hover al pasar el mouse', async () => {
    await renderPanel();

    const row = rowOf('Vale Torres');
    expect(styleOf(row)).not.toContainEqual(
      expect.objectContaining({backgroundColor: '#1D1F27'}),
    );

    await fireEvent(row, 'hoverIn');

    expect(styleOf(row)).toContainEqual(
      expect.objectContaining({backgroundColor: '#1D1F27'}),
    );

    await fireEvent(row, 'hoverOut');

    expect(styleOf(row)).not.toContainEqual(
      expect.objectContaining({backgroundColor: '#1D1F27'}),
    );
  });

  it('no aplica hover sobre la fila que ya está activa', async () => {
    await renderPanel({activeConversationId: 'vale'});

    const row = rowOf('Vale Torres');
    await fireEvent(row, 'hoverIn');

    expect(styleOf(row)).toContainEqual(
      expect.objectContaining({backgroundColor: '#272A34'}),
    );
    expect(styleOf(row)).not.toContainEqual(
      expect.objectContaining({backgroundColor: '#1D1F27'}),
    );
  });

  it('no ofrece el botón de volver si no se pasa onBack', async () => {
    await renderPanel();

    expect(
      screen.queryByRole('button', {name: 'Volver a los mensajes'}),
    ).toBeNull();
  });

  it('vuelve a los mensajes desde el header', async () => {
    const onBack = jest.fn();
    await renderPanel({onBack});

    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver a los mensajes'}),
    );

    expect(onBack).toHaveBeenCalled();
  });

  it('togglea la actividad desde el header', async () => {
    const onToggleActivity = jest.fn();
    await renderPanel({onToggleActivity});

    await fireEvent.press(
      screen.getByRole('button', {name: 'Mostrar actividad'}),
    );

    expect(onToggleActivity).toHaveBeenCalled();
  });

  it('refleja el estado de la actividad en el ícono', async () => {
    await renderPanel({onToggleActivity: jest.fn(), activityVisible: true});

    expect(
      screen.getByRole('button', {
        name: 'Ocultar actividad',
        selected: true,
      }),
    ).toBeTruthy();
  });

  it('mantiene el target táctil mínimo en los tabs', async () => {
    await renderPanel();

    for (const tab of screen.getAllByRole('tab')) {
      expect(tab.props.style).toEqual(
        expect.objectContaining({minHeight: minTouchTarget}),
      );
    }
  });
});

it('filtra por el alias remoto y agrupa por su presencia actualizada', async () => {
  const summary: CachedPublicProfile = {
    username: 'vale',
    profileId: 'profile-vale',
    alias: 'Alias actualizado',
    description: '',
    state: 'idle',
    statusText: '',
    createdAt: '2024-01-01',
    fallbackColor: '#123456',
    avatarUploadId: null,
    avatarCrop: null,
    thumbnailUri: null,
  };
  await render(
    <ProfileProvider
      repository={null}
      publicProfiles={publicProfilesWith({vale: summary})}>
      <FriendsPanel
        directMessages={[conversations[0]!]}
        activeConversationId={null}
        activeTab="idle"
        onSelectTab={jest.fn()}
        onSelectConversation={jest.fn()}
      />
    </ProfileProvider>,
  );
  expect(screen.getByText('Alias actualizado')).toBeOnTheScreen();
  await fireEvent.changeText(
    screen.getByTestId('friends-search'),
    'actualizado',
  );
  expect(screen.getByText('Alias actualizado')).toBeOnTheScreen();
});
