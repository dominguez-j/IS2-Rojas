import {act, fireEvent, render, screen} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import {
  InvitationNotAllowedError,
  type ServerInvitationRepository,
} from '../model/ServerInvitationRepository';
import {InviteServerScreen} from '../view/InviteServerScreen';

const buildLink = (token: string) =>
  `https://discordia.example/invite/${token}`;

function repositoryMock(): jest.Mocked<ServerInvitationRepository> {
  let created = 0;
  return {
    createInvitation: jest.fn().mockImplementation(async () => {
      created += 1;
      return {token: `token-${created}`, expiresAt: null, maxUses: null};
    }),
    listActiveInvitations: jest.fn().mockResolvedValue([]),
    revokeInvitation: jest.fn().mockResolvedValue(undefined),
  };
}

async function renderScreen(
  repository: ServerInvitationRepository,
  copyToClipboard = jest.fn().mockResolvedValue(undefined),
) {
  await render(
    <ToastProvider>
      <InviteServerScreen
        serverId="server-1"
        serverName="Devs Club"
        repository={repository}
        buildLink={buildLink}
        copyToClipboard={copyToClipboard}
      />
    </ToastProvider>,
  );
  return {copyToClipboard};
}

describe('InviteServerScreen', () => {
  afterEach(() => {
    jest.useRealTimers();
  });

  it('genera un enlace al abrirse con las opciones por defecto', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);

    expect(
      await screen.findByText('https://discordia.example/invite/token-1'),
    ).toBeOnTheScreen();
    expect(screen.getByText('Invitar a Devs Club')).toBeOnTheScreen();
    expect(repository.createInvitation).toHaveBeenCalledTimes(1);
    expect(repository.createInvitation).toHaveBeenCalledWith('server-1', {
      maxAgeSeconds: 7 * 24 * 3600,
      maxUses: 0,
    });
    expect(screen.getByTestId('invite-server-limits')).toHaveTextContent(
      'El enlace vence en 7 días y no tiene límite de usos.',
    );
  });

  it('no lista ni revoca invitaciones activas en el modal', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);
    await screen.findByText('https://discordia.example/invite/token-1');

    expect(screen.queryByText('INVITACIONES ACTIVAS')).toBeNull();
    expect(screen.queryByLabelText('Revocar invitación')).toBeNull();
    expect(repository.listActiveInvitations).not.toHaveBeenCalled();
    expect(repository.revokeInvitation).not.toHaveBeenCalled();
  });

  it('copia el enlace y muestra la confirmación', async () => {
    jest.useFakeTimers();
    const {copyToClipboard} = await renderScreen(repositoryMock());
    await screen.findByText('https://discordia.example/invite/token-1');

    await fireEvent.press(screen.getByTestId('invite-server-copy-button'));

    expect(copyToClipboard).toHaveBeenCalledWith(
      'https://discordia.example/invite/token-1',
    );
    expect(screen.getByText('¡Copiado!')).toBeOnTheScreen();

    await act(async () => {
      jest.advanceTimersByTime(2000);
    });
    expect(screen.getByText('Copiar')).toBeOnTheScreen();
  });

  it('genera un enlace nuevo con las opciones elegidas', async () => {
    const repository = repositoryMock();
    await renderScreen(repository);
    await screen.findByText('https://discordia.example/invite/token-1');

    await fireEvent.press(
      screen.getByRole('combobox', {name: 'VENCE DESPUÉS DE'}),
    );
    await fireEvent.press(screen.getByRole('menuitem', {name: '1 hora'}));
    await fireEvent.press(
      screen.getByRole('combobox', {name: 'CANTIDAD MÁXIMA DE USOS'}),
    );
    await fireEvent.press(screen.getByRole('menuitem', {name: '10 usos'}));
    await fireEvent.press(screen.getByText('Generar nuevo enlace'));

    expect(
      await screen.findByText('https://discordia.example/invite/token-2'),
    ).toBeOnTheScreen();
    expect(repository.createInvitation).toHaveBeenLastCalledWith('server-1', {
      maxAgeSeconds: 3600,
      maxUses: 10,
    });
    expect(screen.getByTestId('invite-server-limits')).toHaveTextContent(
      'El enlace vence en 1 hora y se puede usar 10 veces.',
    );
  });

  it('explica cuando el usuario no puede invitar', async () => {
    const repository = repositoryMock();
    repository.createInvitation.mockRejectedValueOnce(
      new InvitationNotAllowedError(),
    );
    await renderScreen(repository);

    expect(
      await screen.findByText(
        'Solo los miembros del servidor pueden invitar a otras personas.',
      ),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('invite-server-copy-button')).toBeDisabled();
  });
});
