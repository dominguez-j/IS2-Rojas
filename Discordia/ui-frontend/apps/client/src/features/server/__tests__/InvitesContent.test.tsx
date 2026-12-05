import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ServerInvitationRepository} from '../../inviteServer/model/ServerInvitationRepository';
import {InvitesContent} from '../view/components/InvitesContent';

const mockPush = jest.fn();

// Sin navigator en los tests: el foco queda siempre en la pantalla.
jest.mock('expo-router', () => ({
  useRouter: () => ({push: mockPush}),
  useIsFocused: () => true,
}));

const activeInvitation = {
  invitationId: 'inv-1',
  createdBy: 'ana',
  createdAt: '2026-10-01T00:00:00.000Z',
  expiresAt: null,
  maxUses: null,
  useCount: 2,
};

function repositoryMock(): jest.Mocked<ServerInvitationRepository> {
  return {
    createInvitation: jest.fn().mockResolvedValue({
      token: 'token-1',
      expiresAt: null,
      maxUses: null,
    }),
    listActiveInvitations: jest.fn().mockResolvedValue([activeInvitation]),
    revokeInvitation: jest.fn().mockResolvedValue(undefined),
  };
}

async function renderContent(repository: ServerInvitationRepository) {
  await render(
    <ToastProvider>
      <InvitesContent
        serverId="server-1"
        serverName="Devs Club"
        repository={repository}
        testID="settings-invites-content"
      />
    </ToastProvider>,
  );
  await waitFor(() =>
    expect(screen.getByTestId('active-invitation-inv-1')).toBeOnTheScreen(),
  );
}

describe('InvitesContent (ajustes → invitaciones)', () => {
  beforeEach(() => {
    mockPush.mockClear();
  });

  it('lista las invitaciones activas al ganar foco, sin crear una', async () => {
    const repository = repositoryMock();
    await renderContent(repository);

    expect(screen.getByTestId('active-invitation-inv-1')).toBeOnTheScreen();
    expect(screen.getByText('2 usados · sin límite')).toBeOnTheScreen();
    expect(repository.listActiveInvitations).toHaveBeenCalledWith('server-1');
    expect(repository.createInvitation).not.toHaveBeenCalled();
  });

  it('revoca una invitación y la saca de la lista', async () => {
    const repository = repositoryMock();
    await renderContent(repository);

    await fireEvent.press(screen.getByLabelText('Revocar invitación'));

    await waitFor(() =>
      expect(repository.revokeInvitation).toHaveBeenCalledWith(
        'server-1',
        'inv-1',
      ),
    );
    await waitFor(() =>
      expect(screen.queryByTestId('active-invitation-inv-1')).toBeNull(),
    );
    expect(screen.getByText(/No hay invitaciones activas/)).toBeOnTheScreen();
  });

  it('abre el modal de invitar desde Crear invitación', async () => {
    const repository = repositoryMock();
    await renderContent(repository);

    await fireEvent.press(screen.getByTestId('invites-create-button'));

    expect(mockPush).toHaveBeenCalledWith({
      pathname: '/invite-server',
      params: {serverId: 'server-1', serverName: 'Devs Club'},
    });
  });
});
