import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import {MemberModerationError} from '../model/ServerErrors';
import type {ServerBan} from '../model/ServerModel';
import type {ServerRepository} from '../model/ServerRepository';
import {BansContent} from '../view/components/BansContent';

const bannedAt = '2026-10-06T12:00:00Z';

const bans: ServerBan[] = [
  {username: 'nico', bannedBy: 'mateo', bannedAt},
  {username: 'vale', bannedBy: 'ana', bannedAt},
];

function repositoryMock(list: ServerBan[] = []): jest.Mocked<ServerRepository> {
  return {
    listServers: jest.fn(),
    getServerDetail: jest.fn(),
    updateServer: jest.fn(),
    moveChannelToCategory: jest.fn(),
    reorderCategory: jest.fn(),
    deleteServer: jest.fn(),
    deleteCategory: jest.fn(),
    updateCategory: jest.fn(),
    listServerMembers: jest.fn(),
    kickMember: jest.fn().mockResolvedValue(undefined),
    leaveServer: jest.fn().mockResolvedValue(undefined),
    banMember: jest.fn().mockResolvedValue(undefined),
    unbanMember: jest.fn().mockResolvedValue(undefined),
    listBans: jest.fn().mockResolvedValue(list),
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

async function renderContent(list: ServerBan[] = []) {
  const repository = repositoryMock(list);
  await render(
    <ToastProvider>
      <BansContent
        serverId="server-1"
        repository={repository}
        testID="settings-bans-content"
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('settings-bans-content')).toBeOnTheScreen(),
  );
  return repository;
}

describe('BansContent (ajustes → baneos)', () => {
  it('lista los bans vigentes con username, autor y fecha', async () => {
    await renderContent(bans);

    expect(screen.getByTestId('ban-row-nico')).toBeOnTheScreen();
    expect(screen.getByTestId('ban-row-vale')).toBeOnTheScreen();
    expect(screen.getByText('@nico')).toBeOnTheScreen();
    expect(
      screen.getByText(
        `Baneado por @mateo · ${new Date(bannedAt).toLocaleString()}`,
      ),
    ).toBeOnTheScreen();
  });

  it('muestra el estado vacío cuando no hay bans', async () => {
    await renderContent([]);

    expect(screen.getByText('No hay usuarios baneados.')).toBeOnTheScreen();
  });

  it('levanta el ban de una fila y la saca de la lista', async () => {
    const repository = await renderContent(bans);

    await fireEvent.press(screen.getByTestId('unban-nico'));

    await waitFor(() =>
      expect(repository.unbanMember).toHaveBeenCalledWith('server-1', 'nico'),
    );
    await waitFor(() =>
      expect(screen.queryByTestId('ban-row-nico')).not.toBeOnTheScreen(),
    );
    expect(screen.getByTestId('ban-row-vale')).toBeOnTheScreen();
    expect(screen.getByTestId('bans-success')).toBeOnTheScreen();
    expect(screen.getByText('Ban levantado a @nico.')).toBeOnTheScreen();
  });

  it('muestra el mensaje del backend cuando no se puede levantar el ban', async () => {
    const repository = await renderContent(bans);
    repository.unbanMember.mockRejectedValueOnce(
      new MemberModerationError(
        'Ese usuario no está baneado en este servidor.',
      ),
    );

    await fireEvent.press(screen.getByTestId('unban-nico'));

    await waitFor(() =>
      expect(screen.getByTestId('bans-error')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText('Ese usuario no está baneado en este servidor.'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('ban-row-nico')).toBeOnTheScreen();
  });

  it('usa un mensaje genérico cuando falla el levantamiento', async () => {
    const repository = await renderContent(bans);
    repository.unbanMember.mockRejectedValueOnce(new Error('boom'));

    await fireEvent.press(screen.getByTestId('unban-nico'));

    await waitFor(() =>
      expect(
        screen.getByText('No se pudo levantar el ban. Intentá de nuevo.'),
      ).toBeOnTheScreen(),
    );
  });

  it('muestra el mensaje del backend cuando no se puede cargar la lista', async () => {
    const repository = repositoryMock();
    repository.listBans.mockRejectedValueOnce(
      new MemberModerationError(
        'No tenés permiso para ver los baneos de este servidor.',
      ),
    );
    await render(
      <ToastProvider>
        <BansContent
          serverId="server-1"
          repository={repository}
          testID="settings-bans-content"
        />
      </ToastProvider>,
    );

    await waitFor(() =>
      expect(screen.getByTestId('bans-error')).toBeOnTheScreen(),
    );
    expect(
      screen.getByText(
        'No tenés permiso para ver los baneos de este servidor.',
      ),
    ).toBeOnTheScreen();
  });
});
