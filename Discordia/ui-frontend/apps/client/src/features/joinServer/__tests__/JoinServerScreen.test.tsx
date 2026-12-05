import {fireEvent, render, screen} from '@testing-library/react-native';

import {ApiError} from '@discordia/api-client';
import {ToastProvider} from '@discordia/design-system';

import {
  InvitationBannedError,
  InvitationUnavailableError,
  type JoinServerRepository,
} from '../model/JoinServerRepository';
import {JoinServerScreen} from '../view/JoinServerScreen';

function repositoryMock(): jest.Mocked<JoinServerRepository> {
  return {joinServer: jest.fn().mockResolvedValue({serverId: 'server-1'})};
}

async function renderScreen(
  overrides: Partial<Parameters<typeof JoinServerScreen>[0]> = {},
) {
  const props = {
    token: 'abc123',
    isAuthenticated: true,
    repository: repositoryMock(),
    onJoined: jest.fn(),
    onLogin: jest.fn(),
    onDismiss: jest.fn(),
    ...overrides,
  };
  await render(
    <ToastProvider>
      <JoinServerScreen {...props} />
    </ToastProvider>,
  );
  return props;
}

describe('JoinServerScreen', () => {
  it('acepta la invitación y abre el servidor', async () => {
    const {repository, onJoined} = await renderScreen();

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));

    expect(repository.joinServer).toHaveBeenCalledWith('abc123');
    expect(onJoined).toHaveBeenCalledWith('server-1');
  });

  it('avisa cuando la invitación venció o se agotó', async () => {
    const repository = repositoryMock();
    repository.joinServer.mockRejectedValueOnce(
      new InvitationUnavailableError(),
    );
    const {onJoined} = await renderScreen({repository});

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));

    expect(
      screen.getByText(
        'La invitación no es válida: puede haber vencido o alcanzado su límite de usos.',
      ),
    ).toBeOnTheScreen();
    expect(onJoined).not.toHaveBeenCalled();
  });

  it('dice que la cuenta está baneada, en vez de culpar a la invitación', async () => {
    const repository = repositoryMock();
    repository.joinServer.mockRejectedValueOnce(new InvitationBannedError());
    const {onJoined} = await renderScreen({repository});

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));

    expect(
      screen.getByText(
        'Tu cuenta está baneada de este servidor, así que no podés unirte con la invitación.',
      ),
    ).toBeOnTheScreen();
    expect(onJoined).not.toHaveBeenCalled();
  });

  it('traduce por estado cuando el error no es del dominio', async () => {
    const repository = repositoryMock();
    repository.joinServer.mockRejectedValueOnce(
      new ApiError(500, {detail: 'Boom'}),
    );
    const {onJoined} = await renderScreen({repository});

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));

    expect(
      screen.getByText(
        'Ocurrió un error en el servidor. Intentá de nuevo más tarde.',
      ),
    ).toBeOnTheScreen();
    expect(onJoined).not.toHaveBeenCalled();
  });

  it('muestra un error genérico y permite reintentar', async () => {
    const repository = repositoryMock();
    repository.joinServer.mockRejectedValueOnce(new Error('network'));
    const {onJoined} = await renderScreen({repository});

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));
    expect(
      screen.getByText('No se pudo aceptar la invitación. Intentá nuevamente.'),
    ).toBeOnTheScreen();

    await fireEvent.press(screen.getByTestId('join-server-accept-button'));
    expect(onJoined).toHaveBeenCalledWith('server-1');
  });

  it('sin sesión ofrece iniciar sesión en vez de unirse', async () => {
    const {repository, onLogin} = await renderScreen({isAuthenticated: false});

    expect(screen.queryByTestId('join-server-accept-button')).toBeNull();
    await fireEvent.press(screen.getByTestId('join-server-login-button'));

    expect(onLogin).toHaveBeenCalledTimes(1);
    expect(repository.joinServer).not.toHaveBeenCalled();
  });

  it('permite descartar la invitación', async () => {
    const {onDismiss, repository} = await renderScreen();

    await fireEvent.press(screen.getByRole('button', {name: 'Ahora no'}));

    expect(onDismiss).toHaveBeenCalledTimes(1);
    expect(repository.joinServer).not.toHaveBeenCalled();
  });
});
