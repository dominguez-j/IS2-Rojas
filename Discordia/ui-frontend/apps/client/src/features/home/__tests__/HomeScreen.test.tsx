import {ApiError} from '@discordia/api-client';
import React from 'react';
import {signal} from '@preact/signals-react';
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {SafeAreaProvider} from 'react-native-safe-area-context';

import {ToastProvider} from '@discordia/design-system';
import type {UserProfileRepository} from '@discordia/design-system';

import type {ReadStateRepository} from '../../server/model/ReadStateRepository';
import type {
  DirectMessageConversation,
  ServerDetail,
  ServerMember,
  ServerSummary,
} from '../../server/model/ServerModel';
import type {ServerRepository} from '../../server/model/ServerRepository';
import type {RoleRepository} from '../../roles/model/RoleRepository';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import {HomeScreen} from '../view/HomeScreen';
import {fakePrivateCallsState} from '../../voice/__tests__/fakes';
import {
  PrivateCallsContext,
  type PrivateCallsState,
} from '../../voice/viewmodel/usePrivateCalls';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {
  CachedPublicProfile,
  CachedThumbnail,
} from '../../../shared/cache/PublicProfileCacheStore';
import {Store} from '../../../shared/repository/store';
import type {OwnershipTransfer} from '../../transferOwnership/model/OwnershipTransferModel';
import type {OwnershipTransferRepository} from '../../transferOwnership/model/OwnershipTransferRepository';

const DEFAULT_PROFILE = {
  profileId: '00000000-0000-0000-0000-000000000001',
  username: 'testuser',
  alias: 'testuser',
  email: 'test@example.com',
  description: 'Este es mi perfil de prueba',
  photo: '',
  createdAt: '2024-01-01',
  statusText: '',
  state: 'online' as const,
};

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

function buildRepository(): ServerRepository {
  return {
    listServers: jest.fn().mockResolvedValue(servers),
    getServerDetail: jest.fn().mockResolvedValue(detail),
    updateServer: jest.fn().mockResolvedValue(servers[0]),
    moveChannelToCategory: jest.fn().mockResolvedValue(undefined),
    reorderCategory: jest.fn().mockResolvedValue(undefined),
    deleteServer: jest.fn().mockResolvedValue(undefined),
    deleteCategory: jest.fn().mockResolvedValue(undefined),
    updateCategory: jest.fn().mockResolvedValue({id: 'c1', name: 'c1'}),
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
    sendMessage: jest.fn().mockResolvedValue({
      id: 'm1',
      authorId: 'yo',
      authorName: 'yo',
      authorInitials: 'YO',
      authorColor: '#2DD4A8',
      text: 'hola',
      time: 'Ahora',
    }),
    subscribeToMessages: jest.fn().mockReturnValue(() => {}),
    editMessage: jest.fn().mockResolvedValue(undefined),
    deleteMessage: jest.fn().mockResolvedValue(undefined),
    toggleReaction: jest.fn().mockResolvedValue(undefined),
    listDirectMessages: jest.fn().mockResolvedValue([]),
  };
}

const roleRepository: RoleRepository = {
  listRoles: jest.fn().mockResolvedValue([]),
  createRole: jest.fn(),
  updateRole: jest.fn(),
  deleteRole: jest.fn(),
  listMembers: jest.fn().mockResolvedValue([]),
  assignRole: jest.fn(),
  removeRole: jest.fn(),
};

describe('HomeScreen', () => {
  it('vuelve y se queda en inicio al tocar "Inicio" aunque selectServerId siga en la URL', async () => {
    const repository = buildRepository();
    const serverInterest = {select: jest.fn()};

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null}>
              <HomeScreen
                repository={repository}
                serverInterest={serverInterest}
                roleRepository={roleRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                onOpenServerSettings={jest.fn()}
                currentUsername="mateo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
                selectServerId="dv"
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });

    // El efecto de `selectServerId` selecciona el servidor automáticamente,
    // simulando el regreso desde crear-canal/crear-categoría con ese param.
    await waitFor(() =>
      expect(screen.getByTestId('channel-list')).toBeOnTheScreen(),
    );

    expect(serverInterest.select).toHaveBeenLastCalledWith(
      'dv',
      expect.any(Function),
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Inicio'}));
    expect(serverInterest.select).toHaveBeenLastCalledWith(null, undefined);

    // `selectServerId` no cambia de valor, pero `selectServer` cambia de
    // identidad al volver a "home"; el efecto no debe re-seleccionar el
    // servidor y pisar la navegación a inicio.
    await waitFor(() =>
      expect(screen.queryByTestId('channel-list')).toBeNull(),
    );
  });

  it('restaura el servidor y el canal de la URL y la mantiene al día al cambiar de lugar', async () => {
    // Un refresh vuelve a montar el home con la ubicación que quedó en la URL.
    const repository = buildRepository();
    const serverInterest = {select: jest.fn()};
    const onLocationChange = jest.fn();

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null}>
              <HomeScreen
                repository={repository}
                serverInterest={serverInterest}
                roleRepository={roleRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                onOpenServerSettings={jest.fn()}
                currentUsername="mateo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
                initialLocation={{serverId: 'dv', channelId: 'bienvenida'}}
                onLocationChange={onLocationChange}
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });

    await waitFor(() =>
      expect(screen.getByTestId('channel-list')).toBeOnTheScreen(),
    );
    expect(repository.getServerDetail).toHaveBeenCalledWith('dv');
    await waitFor(() =>
      expect(onLocationChange).toHaveBeenLastCalledWith({
        serverId: 'dv',
        channelId: 'bienvenida',
      }),
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Inicio'}));

    await waitFor(() => expect(onLocationChange).toHaveBeenLastCalledWith({}));
  });

  it('marca canales y servidores no leídos y da por leído el canal abierto', async () => {
    const repository = buildRepository();
    (repository.listServers as jest.Mock).mockResolvedValue([
      ...servers,
      {
        id: 'ot',
        name: 'Otro',
        label: 'OT',
        color: '#10B981',
        ownerUsername: 'mateo',
      },
    ]);
    (repository.getServerDetail as jest.Mock).mockResolvedValue({
      ...detail,
      categories: [
        {
          id: 'general',
          title: 'General',
          index: 0,
          channels: [
            {
              id: 'bienvenida',
              name: 'bienvenida',
              kind: 'announcement',
              index: 0,
            },
            {id: 'frontend', name: 'frontend', kind: 'text', index: 1},
          ],
        },
      ],
    });
    const readStateRepository: ReadStateRepository = {
      listReadStates: jest.fn().mockResolvedValue([
        {channelId: 'bienvenida', serverId: 'dv', hasUnread: true},
        {channelId: 'frontend', serverId: 'dv', hasUnread: true},
        {channelId: 'charla', serverId: 'ot', hasUnread: true},
      ]),
      markChannelRead: jest.fn().mockResolvedValue(undefined),
      markServerRead: jest.fn().mockResolvedValue(undefined),
      subscribeToActivity: jest.fn().mockReturnValue(() => {}),
      subscribeToMentions: jest.fn().mockReturnValue(() => {}),
      refreshWatchedChannels: jest.fn(),
    };

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null}>
              <HomeScreen
                repository={repository}
                roleRepository={roleRepository}
                readStateRepository={readStateRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                currentUsername="mateo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
                selectServerId="dv"
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });

    await waitFor(() =>
      expect(screen.getByTestId('channel-unread-frontend')).toBeOnTheScreen(),
    );
    expect(screen.queryByTestId('channel-unread-bienvenida')).toBeNull();
    expect(screen.getByTestId('server-unread-ot')).toBeOnTheScreen();
    expect(screen.queryByTestId('server-unread-dv')).toBeNull();
    expect(readStateRepository.markChannelRead).toHaveBeenCalledWith(
      'bienvenida',
    );

    await fireEvent.press(
      screen.getByRole('button', {name: `Opciones de ${detail.name}`}),
    );
    await fireEvent.press(
      screen.getByRole('button', {name: 'Marcar como leído'}),
    );

    expect(readStateRepository.markServerRead).toHaveBeenCalledWith('dv');
    expect(screen.queryByTestId('channel-unread-frontend')).toBeNull();
    expect(screen.getByTestId('server-unread-ot')).toBeOnTheScreen();
  });

  const renderHome = async (repository: ServerRepository) => {
    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null}>
              <HomeScreen
                repository={repository}
                roleRepository={roleRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                onOpenServerSettings={jest.fn()}
                currentUsername="mateo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
                selectServerId="dv"
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });
    await waitFor(() =>
      expect(screen.getByTestId('channel-list')).toBeOnTheScreen(),
    );
  };

  it('aclara cuántos canales caen al confirmar una categoría', async () => {
    const repository = buildRepository();
    jest.mocked(repository.getServerDetail).mockResolvedValue({
      ...detail,
      myPermissions: ['manage_categories'],
    });
    await renderHome(repository);

    await fireEvent.press(
      screen.getByRole('button', {name: 'Eliminar categoría General'}),
    );

    expect(
      screen.getByText('¿Eliminar la categoría General?'),
    ).toBeOnTheScreen();
    expect(
      screen.getByText(
        'Su único canal pasará a la sección general. Esta acción no se puede deshacer.',
      ),
    ).toBeOnTheScreen();
    expect(repository.deleteCategory).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('confirm-delete-modal-confirm'));

    await waitFor(() =>
      expect(repository.deleteCategory).toHaveBeenCalledWith('general'),
    );
  });

  it('sin manage_categories no ofrece editar ni borrar categorías', async () => {
    const repository = buildRepository();
    await renderHome(repository);

    await waitFor(() =>
      expect(screen.getByText('Devs Club')).toBeOnTheScreen(),
    );
    expect(
      screen.queryByRole('button', {name: 'Eliminar categoría General'}),
    ).toBeNull();
    expect(
      screen.queryByRole('button', {name: 'Editar categoría General'}),
    ).toBeNull();
  });

  it('recarga el detalle cuando cambia refreshToken aunque selectServerId sea el mismo', async () => {
    const repository = buildRepository();

    const renderHome = (refreshToken: string) => (
      <SafeAreaProvider
        initialMetrics={{
          frame: {x: 0, y: 0, width: 1024, height: 768},
          insets: {top: 0, left: 0, right: 0, bottom: 0},
        }}>
        <ToastProvider>
          <ProfileProvider repository={null}>
            <HomeScreen
              repository={repository}
              roleRepository={roleRepository}
              onLogout={jest.fn()}
              onCreateServer={jest.fn()}
              onOpenServerSettings={jest.fn()}
              currentUsername="mateo"
              onCreateChannel={jest.fn()}
              onCreateCategory={jest.fn()}
              selectServerId="dv"
              refreshToken={refreshToken}
            />
          </ProfileProvider>
        </ToastProvider>
      </SafeAreaProvider>
    );

    let view!: Awaited<ReturnType<typeof render>>;
    await act(async () => {
      view = await render(renderHome('1'));
    });
    await waitFor(() =>
      expect(repository.getServerDetail).toHaveBeenCalledTimes(1),
    );

    await act(async () => {
      await view.rerender(renderHome('2'));
    });
    await waitFor(() =>
      expect(repository.getServerDetail).toHaveBeenCalledTimes(2),
    );
  });

  it('muestra la transferencia recibida y al aceptarla recarga el servidor activo', async () => {
    const repository = buildRepository();
    const transfer: OwnershipTransfer = {
      id: 't-1',
      serverId: 'dv',
      serverName: 'Devs Club',
      fromUsername: 'owner',
      toUsername: 'yo',
      status: 'pending',
    };
    const ownershipTransferRepository: OwnershipTransferRepository = {
      requestTransfer: jest.fn(),
      getPendingTransfer: jest.fn(),
      listReceivedTransfers: jest.fn().mockResolvedValue([transfer]),
      acceptTransfer: jest
        .fn()
        .mockResolvedValue({...transfer, status: 'accepted'}),
      rejectTransfer: jest.fn(),
    };
    // Con perfil cargado el home no muestra su toast de error, que pisaría al de éxito.
    const userProfileRepository: UserProfileRepository = {
      getUserProfile: jest
        .fn()
        .mockResolvedValue({...DEFAULT_PROFILE, username: 'yo'}),
      updateUserProfile: jest
        .fn()
        .mockResolvedValue({...DEFAULT_PROFILE, username: 'yo'}),
    };

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={userProfileRepository}>
              <HomeScreen
                repository={repository}
                roleRepository={roleRepository}
                ownershipTransferRepository={ownershipTransferRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                onOpenServerSettings={jest.fn()}
                currentUsername="yo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
                selectServerId="dv"
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });
    await waitFor(() =>
      expect(
        screen.getByTestId('received-ownership-transfer-modal'),
      ).toBeOnTheScreen(),
    );
    await waitFor(() =>
      expect(repository.getServerDetail).toHaveBeenCalledTimes(1),
    );

    await fireEvent.press(
      screen.getByTestId('accept-ownership-transfer-button'),
    );

    await waitFor(() =>
      expect(ownershipTransferRepository.acceptTransfer).toHaveBeenCalledWith(
        't-1',
      ),
    );
    await waitFor(() =>
      expect(
        screen.queryByTestId('received-ownership-transfer-modal'),
      ).toBeNull(),
    );
    await waitFor(() =>
      expect(
        screen.getByTestId('ownership-transfer-accepted-toast'),
      ).toBeOnTheScreen(),
    );
    await waitFor(() =>
      expect(repository.getServerDetail).toHaveBeenCalledTimes(2),
    );
  });

  it('abre un borrador de DM al buscar un usuario existente desde el botón', async () => {
    const repository = buildRepository();
    const summary: CachedPublicProfile = {
      username: 'fede',
      profileId: 'profile-fede',
      alias: 'Fede Rojas',
      description: 'Disponible',
      state: 'online',
      statusText: '',
      createdAt: '2024-01-01T00:00:00.000Z',
      fallbackColor: '#123456',
      avatarUploadId: null,
      avatarCrop: null,
      thumbnailUri: null,
    };
    const stores = new Map<string, Store<CachedPublicProfile, unknown>>();
    const publicProfiles = {
      getCachedProfile: jest.fn().mockResolvedValue(summary),
      summaryFor: jest.fn((username: string) => {
        let store = stores.get(username);
        if (!store) {
          store = new Store<CachedPublicProfile, unknown>();
          if (username === 'fede') store.pushValue(summary);
          stores.set(username, store);
        }
        return {store};
      }),
      refreshSummary: jest.fn().mockResolvedValue(undefined),
      refreshSummaries: jest.fn().mockResolvedValue(undefined),
      ensureSummaries: jest.fn().mockResolvedValue(undefined),
      getProfileSummary: jest.fn().mockResolvedValue(summary),
      getProfile: jest.fn(),
      dispose: jest.fn(),
    } as unknown as PublicProfileRepository;

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null} publicProfiles={publicProfiles}>
              <HomeScreen
                repository={repository}
                roleRepository={roleRepository}
                onLogout={jest.fn()}
                onCreateServer={jest.fn()}
                currentUsername="mateo"
                onCreateChannel={jest.fn()}
                onCreateCategory={jest.fn()}
              />
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });

    await waitFor(() =>
      expect(screen.getByTestId('home-new-dm-button')).toBeOnTheScreen(),
    );
    await fireEvent.press(screen.getByTestId('home-new-dm-button'));
    await fireEvent.changeText(screen.getByTestId('new-dm-username'), 'fede');
    await fireEvent.press(screen.getByTestId('new-dm-submit'));

    await waitFor(() =>
      expect(publicProfiles.getProfileSummary).toHaveBeenCalledWith('fede'),
    );
    await waitFor(() =>
      expect(screen.getByTestId('dm-header-name')).toBeOnTheScreen(),
    );
    expect(
      screen.getByRole('button', {name: 'Abrir el perfil de Fede Rojas'}),
    ).toBeOnTheScreen();
  });
});

describe('HomeScreen - llamar desde el perfil del miembro', () => {
  const fede: ServerMember = {
    id: 'fede',
    name: 'Fede Rojas',
    initials: 'FR',
    color: '#123456',
    state: 'online',
    username: 'fede',
  };
  const fedeDm: DirectMessageConversation = {...fede, id: 'dm-fede'};

  /** Renderiza el servidor con `fede` en la lista de miembros y abre su perfil. */
  async function openFedeProfile(
    directMessages: DirectMessageConversation[],
    privateCalls: PrivateCallsState,
  ) {
    const repository = buildRepository();
    jest.mocked(repository.listServerMembers).mockResolvedValue([fede]);
    jest
      .mocked(repository.listDirectMessages)
      .mockResolvedValue(directMessages);

    await act(async () => {
      await render(
        <SafeAreaProvider
          initialMetrics={{
            frame: {x: 0, y: 0, width: 1024, height: 768},
            insets: {top: 0, left: 0, right: 0, bottom: 0},
          }}>
          <ToastProvider>
            <ProfileProvider repository={null}>
              <PrivateCallsContext.Provider value={privateCalls}>
                <HomeScreen
                  repository={repository}
                  roleRepository={roleRepository}
                  onLogout={jest.fn()}
                  onCreateServer={jest.fn()}
                  currentUsername="mateo"
                  onCreateChannel={jest.fn()}
                  onCreateCategory={jest.fn()}
                  selectServerId="dv"
                />
              </PrivateCallsContext.Provider>
            </ProfileProvider>
          </ToastProvider>
        </SafeAreaProvider>,
      );
    });

    // Con `selectServerId` el servidor se abre solo. En el layout compacto (el de los tests) la
    // lista de miembros se abre desde la cabecera del canal.
    await waitFor(() =>
      expect(screen.getByTestId('channel-list')).toBeOnTheScreen(),
    );
    await fireEvent.press(
      await screen.findByRole('button', {name: 'Canal bienvenida'}),
    );
    await fireEvent.press(
      await screen.findByRole('button', {name: 'Mostrar miembros'}),
    );
    await fireEvent.press(await screen.findByLabelText('Miembro Fede Rojas'));
  }

  it('con conversación existente, videollamar abre el DM e inicia la videollamada', async () => {
    const privateCalls = fakePrivateCallsState();
    await openFedeProfile([fedeDm], privateCalls);

    await fireEvent.press(
      await screen.findByRole('button', {name: 'Videollamar a Fede Rojas'}),
    );

    expect(privateCalls.start).toHaveBeenCalledWith(
      {conversationId: 'dm-fede', username: 'fede', name: 'Fede Rojas'},
      {video: true},
    );
  });

  it('sin conversación, llamar no inicia la llamada y deja el aviso en el borrador', async () => {
    const privateCalls = fakePrivateCallsState();
    await openFedeProfile([], privateCalls);

    await fireEvent.press(
      await screen.findByRole('button', {name: 'Llamar a Fede Rojas'}),
    );

    expect(privateCalls.start).not.toHaveBeenCalled();
    expect(privateCalls.notify).toHaveBeenCalledWith(
      'draft:fede',
      'Para llamar a Fede Rojas, primero mandale un mensaje.',
    );
  });
});

it('actualiza la TN propia en mensajes existentes y en la vista previa de voz', async () => {
  const repository = buildRepository();
  jest.mocked(repository.getServerDetail).mockResolvedValue({
    ...detail,
    categories: [
      {
        ...detail.categories[0]!,
        channels: [
          ...detail.categories[0]!.channels,
          {id: 'voz', name: 'Voz', kind: 'voice', index: 1},
        ],
      },
    ],
  });
  jest.mocked(repository.listMessages).mockResolvedValue({
    items: [
      {
        id: 'own-message',
        authorId: 'testuser',
        authorName: 'Testuser',
        authorInitials: 'T',
        authorColor: '#123456',
        isCurrentUser: true,
        text: 'Mensaje propio',
        time: '10:00',
      },
    ],
    nextBefore: null,
    nextAfter: null,
  });
  const original = 'https://images.example/original';
  const userProfileRepository = {
    getUserProfile: jest
      .fn()
      .mockResolvedValue({...DEFAULT_PROFILE, photo: original}),
    updateUserProfile: jest.fn(),
  };
  const thumbnail = signal<CachedThumbnail | null>(null);
  const publicProfiles = {
    summaryFor: () => ({thumbnail}),
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
  } as unknown as PublicProfileRepository;
  const publish = (thumbnailUri: string) =>
    act(async () => {
      thumbnail.value = {
        avatarUploadId: 'updated',
        avatarCrop: null,
        fallbackColor: '#123456',
        thumbnailUri,
      };
    });

  await render(
    <SafeAreaProvider
      initialMetrics={{
        frame: {x: 0, y: 0, width: 1024, height: 768},
        insets: {top: 0, left: 0, right: 0, bottom: 0},
      }}>
      <ToastProvider>
        <ProfileProvider
          repository={userProfileRepository}
          publicProfiles={publicProfiles}>
          <HomeScreen
            repository={repository}
            roleRepository={roleRepository}
            currentUsername="testuser"
            selectServerId="dv"
            onLogout={jest.fn()}
            onCreateServer={jest.fn()}
            onCreateChannel={jest.fn()}
            onCreateCategory={jest.fn()}
          />
        </ProfileProvider>
      </ToastProvider>
    </SafeAreaProvider>,
  );

  await fireEvent.press(
    await screen.findByRole('button', {name: 'Canal bienvenida'}),
  );
  const messageImage = 'message-avatar-own-message-image';
  await waitFor(() =>
    expect(screen.getByTestId(messageImage).props.source.uri).toBe(original),
  );
  await publish('https://images.example/chat-tn');
  expect(screen.getByTestId(messageImage).props.source.uri).toBe(
    'https://images.example/chat-tn',
  );

  const back = screen.queryByRole('button', {name: /volver/i});
  if (back) await fireEvent.press(back);
  await fireEvent.press(await screen.findByRole('button', {name: 'Canal Voz'}));
  expect(
    (await screen.findByTestId('voice-preview-avatar-image')).props.source.uri,
  ).toBe('https://images.example/chat-tn');
  await publish('https://images.example/voice-tn');
  expect(
    screen.getByTestId('voice-preview-avatar-image').props.source.uri,
  ).toBe('https://images.example/voice-tn');
  expect(screen.getByRole('button', {name: 'Entrar a Voz'})).toBeOnTheScreen();
  expect(userProfileRepository.getUserProfile).toHaveBeenCalledTimes(1);
});

it('muestra el toast de archivo pendiente desde un canal de Home', async () => {
  const repository = buildRepository();
  const uploadId = '55555555-5555-4555-8555-555555555555';
  jest.mocked(repository.listMessages).mockResolvedValue({
    items: [
      {
        id: 'archivo',
        authorId: 'mateo',
        authorName: 'Mateo',
        authorInitials: 'M',
        authorColor: '#123456',
        text: '',
        time: '10:00',
        attachment: {uploadId, filename: 'informe.pdf', status: 'pending'},
      },
    ],
    nextBefore: null,
    nextAfter: null,
  });
  const requestAttachmentDownload = jest
    .fn()
    .mockRejectedValue(new ApiError(409, {code: 'UPLOAD_PENDING'}));
  const userProfileRepository = {
    getUserProfile: jest.fn().mockResolvedValue(DEFAULT_PROFILE),
    updateUserProfile: jest.fn(),
  };

  await render(
    <SafeAreaProvider
      initialMetrics={{
        frame: {x: 0, y: 0, width: 1024, height: 768},
        insets: {top: 0, left: 0, right: 0, bottom: 0},
      }}>
      <ToastProvider>
        <ProfileProvider repository={userProfileRepository}>
          <HomeScreen
            repository={repository}
            roleRepository={roleRepository}
            currentUsername="testuser"
            selectServerId="dv"
            requestAttachmentDownload={requestAttachmentDownload}
            onLogout={jest.fn()}
            onCreateServer={jest.fn()}
            onCreateChannel={jest.fn()}
            onCreateCategory={jest.fn()}
          />
        </ProfileProvider>
      </ToastProvider>
    </SafeAreaProvider>,
  );
  await fireEvent.press(
    await screen.findByRole('button', {name: 'Canal bienvenida'}),
  );
  await fireEvent.press(
    await screen.findByRole('link', {name: 'Descargar informe.pdf'}),
    {
      stopPropagation: jest.fn(),
    },
  );
  expect(requestAttachmentDownload).toHaveBeenCalledWith(
    uploadId,
    expect.any(AbortSignal),
  );
  expect(
    await screen.findByText(
      'El archivo todavía no está disponible. Volvé a intentar en unos minutos.',
    ),
  ).toBeOnTheScreen();
});
