import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import type {
  DirectMessageConversation,
  DirectMessageSearchPage,
  DirectMessageSearchResult,
} from '../../server/model/ServerModel';
import {DmMessageSearchModal} from '../view/DmMessageSearchModal';

const conversation: DirectMessageConversation = {
  id: 'dm-1',
  name: 'Mateo',
  username: 'mateo',
  initials: 'MA',
  color: '#8B5CF6',
  state: 'online',
};

const result: DirectMessageSearchResult = {
  id: 'm1',
  conversationId: 'dm-1',
  authorId: 'mateo',
  authorName: 'mateo',
  authorInitials: 'MA',
  authorColor: '#8B5CF6',
  isCurrentUser: false,
  text: 'hola mundo',
  time: 'Hoy a las 10:00',
  seq: 1,
};

const emptyPage: DirectMessageSearchPage = {items: [], total: 0};

async function renderModal(
  onSearchMessages: jest.Mock = jest.fn().mockResolvedValue({
    items: [result],
    total: 1,
  }),
) {
  const onClose = jest.fn();
  const onSelectResult = jest.fn();
  await render(
    <DmMessageSearchModal
      conversation={conversation}
      currentUsername="lucia"
      currentUserColor="#2DD4A8"
      currentUserName="Lucía"
      currentUserInitials="LU"
      onSearchMessages={onSearchMessages}
      onClose={onClose}
      onSelectResult={onSelectResult}
    />,
  );
  return {onSearchMessages, onClose, onSelectResult};
}

describe('DmMessageSearchModal', () => {
  it('busca dentro de la conversación y abre el resultado elegido', async () => {
    const {onSearchMessages, onClose, onSelectResult} = await renderModal();

    await fireEvent.changeText(screen.getByTestId('dm-search-input'), 'hola');
    await fireEvent.press(screen.getByTestId('dm-search-submit'));

    await waitFor(() => expect(onSearchMessages).toHaveBeenCalled());
    expect(onSearchMessages).toHaveBeenCalledWith('hola', undefined, 20, 0);
    await waitFor(() =>
      expect(screen.getByText('hola mundo')).toBeOnTheScreen(),
    );
    expect(screen.getByText('Mateo')).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('dm-search-result-m1'));

    expect(onSelectResult).toHaveBeenCalledWith(result);
    expect(onClose).toHaveBeenCalled();
  });

  it('filtra por los participantes de la conversación', async () => {
    const {onSearchMessages} = await renderModal();

    await fireEvent.changeText(screen.getByTestId('dm-search-input'), 'hola');
    await fireEvent.press(screen.getByLabelText('Autor'));
    await fireEvent.press(screen.getByLabelText('Mateo (@mateo)'));
    await fireEvent.press(screen.getByTestId('dm-search-submit'));

    await waitFor(() =>
      expect(onSearchMessages).toHaveBeenCalledWith('hola', 'mateo', 20, 0),
    );
  });

  it('muestra el estado vacío cuando no hay coincidencias', async () => {
    await renderModal(jest.fn().mockResolvedValue(emptyPage));

    await fireEvent.changeText(screen.getByTestId('dm-search-input'), 'zzz');
    await fireEvent.press(screen.getByTestId('dm-search-submit'));

    await waitFor(() =>
      expect(screen.getByTestId('dm-search-empty')).toBeOnTheScreen(),
    );
  });
});
