import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';
import {Keyboard} from 'react-native';

import type {CachedPublicProfile} from '../../../shared/cache/PublicProfileCacheStore';
import {ProfileProvider} from '../../../shared/profile/ProfileProvider';
import {Store} from '../../../shared/repository/store';
import type {PublicProfileRepository} from '../../profile/model/PublicProfileRepository';
import type {
  MemberGroups,
  MessageSearchResult,
  ServerDetail,
} from '../model/ServerModel';
import {MessageSearchModal} from '../view/MessageSearchModal';

const server: ServerDetail = {
  id: 'dv',
  name: 'Devs Club',
  label: 'DV',
  color: '#3B82F6',
  ownerUsername: 'mateo',
  myPermissions: [],
  categories: [
    {
      id: 'general',
      title: 'General',
      index: 0,
      channels: [
        {id: 'general', name: 'general', kind: 'text', index: 0},
        {id: 'memes', name: 'memes', kind: 'text', index: 1},
      ],
    },
  ],
};

const memberGroups: MemberGroups = {
  online: [
    {
      id: 'mateo',
      name: 'Mateo',
      initials: 'MA',
      color: '#8B5CF6',
      state: 'online',
      username: 'mateo',
    },
  ],
  roles: [],
};

const result: MessageSearchResult = {
  id: 'm1',
  channelId: 'general',
  authorId: 'mateo',
  authorName: 'Mateo',
  authorInitials: 'MA',
  authorColor: '#8B5CF6',
  text: 'hola mundo',
  time: 'Hoy a las 10:00',
};

async function renderModal(
  onSearchMessages = jest.fn().mockResolvedValue({items: [result], total: 1}),
  publicProfiles: PublicProfileRepository | null = null,
) {
  const onClose = jest.fn();
  const onSelectResult = jest.fn();
  const modal = (
    <MessageSearchModal
      server={server}
      memberGroups={memberGroups}
      onSearchMessages={onSearchMessages}
      onClose={onClose}
      onSelectResult={onSelectResult}
      currentUserColor="#2DD4A8"
    />
  );
  await render(
    publicProfiles ? (
      <ProfileProvider repository={null} publicProfiles={publicProfiles}>
        {modal}
      </ProfileProvider>
    ) : (
      modal
    ),
  );
  return {onSearchMessages, onClose, onSelectResult};
}

function publicProfilesWith(
  summary: CachedPublicProfile,
): PublicProfileRepository {
  const store = new Store<CachedPublicProfile, unknown>();
  store.pushValue(summary);
  return {
    getCachedProfile: jest.fn(),
    summaryFor: jest.fn(() => ({store})),
    refreshSummary: jest.fn().mockResolvedValue(undefined),
    refreshSummaries: jest.fn().mockResolvedValue(undefined),
    ensureSummaries: jest.fn().mockResolvedValue(undefined),
    getProfileSummary: jest.fn(),
    getProfile: jest.fn(),
    dispose: jest.fn(),
  } as unknown as PublicProfileRepository;
}

describe('MessageSearchModal', () => {
  it('busca por texto y abre el canal del resultado elegido', async () => {
    const {onSearchMessages, onClose, onSelectResult} = await renderModal();

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'hola',
    );
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() => expect(onSearchMessages).toHaveBeenCalled());
    await waitFor(() =>
      expect(screen.getByText('hola mundo')).toBeOnTheScreen(),
    );
    expect(onSearchMessages).toHaveBeenCalledWith('hola', undefined, 20, 0);
    expect(screen.getByText('general')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('message-search-result-m1'));

    expect(onSelectResult).toHaveBeenCalledWith(result);
    expect(onClose).toHaveBeenCalled();
  });

  it('usa el alias y la foto públicos en los resultados', async () => {
    const summary: CachedPublicProfile = {
      username: 'mateo',
      profileId: 'profile-mateo',
      alias: 'Mateo Remoto',
      description: '',
      state: 'online',
      statusText: '',
      createdAt: '2024-01-01T00:00:00.000Z',
      fallbackColor: '#123456',
      avatarUploadId: 'upload-1',
      avatarCrop: null,
      thumbnailUri: 'blob:tn-mateo',
    };
    await renderModal(undefined, publicProfilesWith(summary));

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'hola',
    );
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() =>
      expect(screen.getByText('Mateo Remoto')).toBeOnTheScreen(),
    );
    expect(
      screen.getByTestId('message-search-avatar-m1-image').props.source,
    ).toEqual({uri: 'blob:tn-mateo'});
  });

  it('filtra la búsqueda por autor', async () => {
    const {onSearchMessages} = await renderModal();

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'hola',
    );
    await fireEvent.press(screen.getByLabelText('Autor'));
    await fireEvent.press(screen.getByLabelText('Mateo (@mateo)'));
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() =>
      expect(onSearchMessages).toHaveBeenCalledWith('hola', 'mateo', 20, 0),
    );
  });

  it('muestra páginas y pide la siguiente con offset', async () => {
    const {onSearchMessages} = await renderModal(
      jest.fn().mockResolvedValue({items: [result], total: 45}),
    );

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'hola',
    );
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() =>
      expect(screen.getByTestId('message-search-pagination')).toBeOnTheScreen(),
    );
    await fireEvent.press(screen.getByLabelText('Página 2'));

    await waitFor(() =>
      expect(onSearchMessages).toHaveBeenLastCalledWith(
        'hola',
        undefined,
        20,
        20,
      ),
    );
  });

  it('cierra el teclado al buscar, con el botón o con la tecla del teclado', async () => {
    const dismiss = jest.spyOn(Keyboard, 'dismiss');
    try {
      await renderModal();

      await fireEvent.changeText(
        screen.getByTestId('message-search-input'),
        'hola',
      );
      await fireEvent.press(screen.getByTestId('message-search-submit'));
      expect(dismiss).toHaveBeenCalledTimes(1);

      await fireEvent(
        screen.getByTestId('message-search-input'),
        'submitEditing',
      );
      expect(dismiss).toHaveBeenCalledTimes(2);
    } finally {
      dismiss.mockRestore();
    }
  });

  it('muestra el estado vacío cuando no hay resultados', async () => {
    await renderModal(jest.fn().mockResolvedValue({items: [], total: 0}));

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'nada',
    );
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() =>
      expect(screen.getByTestId('message-search-empty')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText(
        'No se encontraron mensajes que coincidan con la búsqueda.',
      ),
    ).toBeOnTheScreen();
  });

  it('muestra el error de red', async () => {
    await renderModal(jest.fn().mockRejectedValue(new Error('boom')));

    await fireEvent.changeText(
      screen.getByTestId('message-search-input'),
      'hola',
    );
    await fireEvent.press(screen.getByTestId('message-search-submit'));

    await waitFor(() =>
      expect(
        screen.getByText('No se pudieron buscar los mensajes.'),
      ).toBeOnTheScreen(),
    );
  });
});
