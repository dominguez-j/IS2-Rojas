import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {CreateChannelRepository} from '../model/CreateChannelRepository';
import {CreateChannelScreen} from '../view/CreateChannelScreen';

const nameInput = () =>
  screen.getByTestId('text-input-name-create-channel-form');
const topicInput = () =>
  screen.getByTestId('text-input-topic-create-channel-form');
const submit = () =>
  fireEvent.press(screen.getByTestId('create-channel-submit-button'));

function repositoryMock(): jest.Mocked<CreateChannelRepository> {
  return {createChannel: jest.fn().mockResolvedValue(undefined)};
}

describe('CreateChannelScreen', () => {
  it('conecta el error de Zod y no envía un nombre vacío', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateChannelScreen serverId="server-1" repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '');
    await submit();
    expect(
      screen.getByText('El nombre del canal no puede estar vacío'),
    ).toBeOnTheScreen();
    expect(repository.createChannel).not.toHaveBeenCalled();
  });

  it('envía el nombre recortado, el tema y notifica la creación', async () => {
    const repository = repositoryMock();
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateChannelScreen
          serverId="server-1"
          repository={repository}
          onCreated={onCreated}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '  general  ');
    await fireEvent.changeText(topicInput(), '  Canal principal  ');
    await submit();
    expect(repository.createChannel).toHaveBeenCalledWith(
      'server-1',
      'general',
      'TEXT',
      undefined,
      'Canal principal',
    );
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('envía el nombre sin tema cuando está vacío', async () => {
    const repository = repositoryMock();
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateChannelScreen
          serverId="server-1"
          repository={repository}
          onCreated={onCreated}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '  general  ');
    await fireEvent.changeText(topicInput(), '');
    await submit();
    expect(repository.createChannel).toHaveBeenCalledWith(
      'server-1',
      'general',
      'TEXT',
      undefined,
      undefined,
    );
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('rechaza un tema demasiado largo', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateChannelScreen serverId="server-1" repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'general');
    await fireEvent.changeText(topicInput(), 'd'.repeat(31));
    await submit();
    expect(
      screen.getByText('El tema no puede superar los 30 caracteres'),
    ).toBeOnTheScreen();
    expect(repository.createChannel).not.toHaveBeenCalled();
  });

  it('conserva el valor y permite reintentar tras un error', async () => {
    const repository = repositoryMock();
    repository.createChannel.mockRejectedValueOnce(
      new Error('Backend unavailable'),
    );
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateChannelScreen
          serverId="server-1"
          repository={repository}
          onCreated={onCreated}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'general');
    await submit();
    await waitFor(() =>
      expect(
        screen.getByText('No se pudo crear el canal. Intentá nuevamente.'),
      ).toBeOnTheScreen(),
    );
    expect(nameInput()).toHaveProp('value', 'general');
    expect(onCreated).not.toHaveBeenCalled();
    await submit();
    expect(repository.createChannel).toHaveBeenCalledTimes(2);
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('ejecuta cancelar sin crear un canal', async () => {
    const repository = repositoryMock();
    const onCancel = jest.fn();
    await render(
      <ToastProvider>
        <CreateChannelScreen
          serverId="server-1"
          repository={repository}
          onCancel={onCancel}
        />
      </ToastProvider>,
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Cerrar'}));
    expect(onCancel).toHaveBeenCalledTimes(1);
    expect(repository.createChannel).not.toHaveBeenCalled();
  });
});
