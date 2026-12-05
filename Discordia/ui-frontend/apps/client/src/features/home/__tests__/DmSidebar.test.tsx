import React, {type ReactElement} from 'react';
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
import {DmSidebar} from '../view/DmSidebar';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import type {UserProfileRepository} from '@discordia/design-system';
import {fakeVoiceSession} from '../../voice/__tests__/fakes';
import {VoiceSessionContext} from '../../voice/viewmodel/useVoiceSession';

function renderSidebar(element: ReactElement) {
  return render(element, {
    wrapper: ({children}) => (
      <ProfileProvider repository={null}>{children}</ProfileProvider>
    ),
  });
}

const publicSummary: CachedPublicProfile = {
  username: 'mica',
  profileId: 'profile-mica',
  alias: 'Mica Remota',
  description: '',
  state: 'idle',
  statusText: 'En una call',
  createdAt: '2024-01-01T00:00:00.000Z',
  fallbackColor: '#123456',
  avatarUploadId: 'upload-1',
  avatarCrop: null,
  thumbnailUri: 'blob:tn-mica',
};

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

const conversations: DirectMessageConversation[] = [
  {
    id: 'mica',
    name: 'Mica Fernández',
    username: 'mica',
    initials: 'MF',
    color: '#8B5CF6',
    state: 'online',
    lastMessagePreview: 'Dale, nos vemos a las 9',
  },
];

describe('DmSidebar', () => {
  it('la franja de una llamada privada vuelve a abrir su conversación', async () => {
    const onSelectConversation = jest.fn();
    await renderSidebar(
      <VoiceSessionContext.Provider
        value={fakeVoiceSession({
          status: 'connected',
          room: {
            serverId: '',
            channelId: 'dm:mica',
            channelName: 'Mica Fernández',
            call: {
              callId: 'call-1',
              conversationId: 'mica',
              peerUsername: 'mica',
            },
          },
        })}>
        <DmSidebar
          conversations={conversations}
          activeConversationId={null}
          onSelectConversation={onSelectConversation}
          onLogout={jest.fn()}
          muted={false}
          deafened={false}
          onToggleMute={jest.fn()}
          onToggleDeafen={jest.fn()}
        />
      </VoiceSessionContext.Provider>,
    );

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Volver a la llamada con Mica Fernández',
      }),
    );

    expect(onSelectConversation).toHaveBeenCalledWith('mica');
  });

  it('muestra la descripción del perfil resumido mientras espera al servidor', async () => {
    const repository: UserProfileRepository = {
      getCompactProfile: jest.fn().mockResolvedValue({
        username: 'mateo',
        alias: 'Mateo',
        description: 'Disponible para charlar',
        state: 'idle',
        fallbackColor: '#123456',
        photo: null,
      }),
      getUserProfile: jest.fn(() => new Promise(() => {})),
      updateUserProfile: jest.fn(),
    };
    await render(
      <ProfileProvider repository={repository}>
        <DmSidebar
          conversations={conversations}
          activeConversationId={null}
          onSelectConversation={jest.fn()}
          onLogout={jest.fn()}
          muted={false}
          deafened={false}
          onToggleMute={jest.fn()}
          onToggleDeafen={jest.fn()}
        />
      </ProfileProvider>,
    );

    expect(await screen.findByTestId('footer-state-text')).toHaveTextContent(
      'Disponible para charlar',
    );
  });

  it('muestra el indicador propio cuando desbordan las conversaciones', async () => {
    const manyConversations: DirectMessageConversation[] = Array.from(
      {length: 12},
      (_, index) => ({
        id: `chat-${index}`,
        name: `Chat ${index}`,
        initials: 'CH',
        color: '#8B5CF6',
        state: 'online',
        lastMessagePreview: 'Mensaje de prueba',
      }),
    );
    await renderSidebar(
      <DmSidebar
        conversations={manyConversations}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    const list = screen.getByTestId('home-conversation-list');
    await fireEvent(list, 'layout', {
      nativeEvent: {layout: {width: 240, height: 180, x: 0, y: 0}},
    });
    await fireEvent(list, 'contentSizeChange', 240, 700);

    expect(
      screen.getByTestId('home-conversation-list-indicator'),
    ).toBeOnTheScreen();
  });

  it('mantiene el borde del buscador en el contenedor y resalta el foco', async () => {
    await renderSidebar(
      <DmSidebar
        conversations={conversations}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    const shell = screen.getByTestId('home-conversation-search-shell');
    const input = screen.getByTestId('home-conversation-search');
    expect(shell.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 1,
          borderColor: '#2A2C36',
        }),
      ]),
    );
    expect(input.props.underlineColorAndroid).toBe('transparent');
    expect(input.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          borderWidth: 0,
          borderColor: 'transparent',
        }),
        expect.objectContaining({outlineStyle: 'none'}),
      ]),
    );

    await fireEvent(input, 'focus');

    expect(shell.props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#2DD4A8'}),
      ]),
    );
  });

  it('abre la conversación seleccionada y marca el chat activo', async () => {
    const onSelectConversation = jest.fn();
    await renderSidebar(
      <DmSidebar
        conversations={conversations}
        activeConversationId="mica"
        onSelectConversation={onSelectConversation}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    const conversation = screen.getByRole('button', {
      name: 'Conversación con Mica Fernández',
    });
    expect(conversation.props.accessibilityState.selected).toBe(true);

    await fireEvent.press(conversation);

    expect(onSelectConversation).toHaveBeenCalledWith('mica');
  });

  it('muestra el alias y la miniatura del catálogo público en DMs', async () => {
    await render(
      <ProfileProvider
        repository={null}
        publicProfiles={publicProfilesWith({mica: publicSummary})}>
        <DmSidebar
          conversations={conversations}
          activeConversationId={null}
          onSelectConversation={jest.fn()}
          onLogout={jest.fn()}
          muted={false}
          deafened={false}
          onToggleMute={jest.fn()}
          onToggleDeafen={jest.fn()}
        />
      </ProfileProvider>,
    );

    expect(await screen.findByText('Mica Remota')).toBeOnTheScreen();
    expect(
      screen.getByTestId('dm-conversation-avatar-mica-image').props.source,
    ).toEqual({uri: 'blob:tn-mica'});
    expect(screen.queryByText('Mica Fernández')).toBeNull();
  });

  it('abre el modal de nuevo mensaje directo desde el botón', async () => {
    const onNewDirectMessage = jest.fn();
    await renderSidebar(
      <DmSidebar
        conversations={conversations}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onNewDirectMessage={onNewDirectMessage}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    await fireEvent.press(screen.getByTestId('home-new-dm-button'));

    expect(onNewDirectMessage).toHaveBeenCalledTimes(1);
  });

  it('filtra las conversaciones por nombre al buscar', async () => {
    const user = userEvent.setup({delay: 0});
    const conversations: DirectMessageConversation[] = [
      {
        id: 'mica',
        name: 'Mica Fernández',
        initials: 'MF',
        color: '#8B5CF6',
        state: 'online',
        lastMessagePreview: 'Hola',
      },
      {
        id: 'juli',
        name: 'Juli Gómez',
        initials: 'JG',
        color: '#3B82F6',
        state: 'online',
        lastMessagePreview: 'Cómo estás',
      },
    ];
    await renderSidebar(
      <DmSidebar
        conversations={conversations}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    expect(
      screen.getByRole('button', {name: 'Conversación con Mica Fernández'}),
    ).toBeOnTheScreen();
    expect(
      screen.getByRole('button', {name: 'Conversación con Juli Gómez'}),
    ).toBeOnTheScreen();

    const searchInput = screen.getByTestId('home-conversation-search');
    await user.type(searchInput, 'Mica');

    expect(
      screen.getByRole('button', {name: 'Conversación con Mica Fernández'}),
    ).toBeOnTheScreen();
    expect(
      screen.queryByRole('button', {name: 'Conversación con Juli Gómez'}),
    ).toBeNull();
  });

  it('filtra las conversaciones por username además del nombre visible', async () => {
    const user = userEvent.setup({delay: 0});
    const byUsername: DirectMessageConversation[] = [
      {
        id: 'mica',
        name: 'Mica',
        username: 'micafernandez',
        initials: 'MI',
        color: '#8B5CF6',
        state: 'online',
        lastMessagePreview: 'Hola',
      },
    ];
    await renderSidebar(
      <DmSidebar
        conversations={byUsername}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    await user.type(
      screen.getByTestId('home-conversation-search'),
      'fernandez',
    );

    expect(
      screen.getByRole('button', {name: 'Conversación con Mica'}),
    ).toBeOnTheScreen();
  });

  it('oculta el badge de no leídos de la conversación abierta', async () => {
    const unread = [{...conversations[0]!, unreadCount: 2}];
    await renderSidebar(
      <DmSidebar
        conversations={unread}
        activeConversationId="mica"
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    expect(screen.queryByText('2')).toBeNull();
  });

  it('muestra el badge de no leídos en una conversación que no está abierta', async () => {
    const unread = [{...conversations[0]!, unreadCount: 2}];
    await renderSidebar(
      <DmSidebar
        conversations={unread}
        activeConversationId={null}
        onSelectConversation={jest.fn()}
        onLogout={jest.fn()}
        muted={false}
        deafened={false}
        onToggleMute={jest.fn()}
        onToggleDeafen={jest.fn()}
      />,
    );

    expect(screen.getByText('2')).toBeOnTheScreen();
  });
});
