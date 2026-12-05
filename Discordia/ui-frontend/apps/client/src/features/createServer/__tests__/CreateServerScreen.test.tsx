import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react-native';

import {spacing, ToastProvider} from '@discordia/design-system';

import type {CreateServerRepository} from '../model/CreateServerRepository';
import {CreateServerScreen} from '../view/CreateServerScreen';

const nameInput = () =>
  screen.getByTestId('text-input-name-create-server-form');
const descriptionInput = () =>
  screen.getByTestId('text-input-description-create-server-form');
const submit = () =>
  fireEvent.press(screen.getByTestId('create-server-submit-button'));

function repositoryMock(): jest.Mocked<CreateServerRepository> {
  return {createServer: jest.fn().mockResolvedValue('server-1')};
}

describe('CreateServerScreen', () => {
  it('reserva espacio para la barra y mantiene Crear fuera del contenido desplazable', async () => {
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repositoryMock()} />
      </ToastProvider>,
    );

    const scroll = screen.getByTestId('create-server-scroll');
    expect(scroll.props.contentContainerStyle).toEqual(
      expect.objectContaining({paddingEnd: spacing.md}),
    );
    expect(
      within(scroll).getByTestId('text-input-name-create-server-form'),
    ).toBeOnTheScreen();
    expect(
      within(scroll).queryByTestId('create-server-submit-button'),
    ).toBeNull();
    expect(screen.getByTestId('create-server-submit-button')).toBeOnTheScreen();
  });

  it('conecta el error de Zod al campo y no envía un nombre vacío', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '');
    await submit();
    expect(
      screen.getByText('El nombre del servidor no puede estar vacío'),
    ).toBeOnTheScreen();
    expect(repository.createServer).not.toHaveBeenCalled();
  });

  it('impide enviar una descripción demasiado larga', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'Devs');
    await fireEvent.changeText(descriptionInput(), 'd'.repeat(1025));
    await submit();
    expect(
      screen.getByText(
        'La descripción del servidor no puede superar los 1024 caracteres',
      ),
    ).toBeOnTheScreen();
    expect(repository.createServer).not.toHaveBeenCalled();
  });

  it('normaliza ambos campos y notifica la creación exitosa', async () => {
    const repository = repositoryMock();
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} onCreated={onCreated} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '  Devs  ');
    await fireEvent.changeText(descriptionInput(), '  Comunidad  ');
    await submit();
    expect(repository.createServer).toHaveBeenCalledWith('Devs', 'Comunidad');
    expect(repository.createServer).toHaveBeenCalledTimes(1);
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('permite crear sin completar la descripción opcional', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'Devs');
    await submit();
    expect(repository.createServer).toHaveBeenCalledWith('Devs', undefined);
  });

  it('conserva los valores tras un error y permite reintentar con éxito', async () => {
    const repository = repositoryMock();
    repository.createServer.mockRejectedValueOnce(
      new Error('Backend unavailable'),
    );
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} onCreated={onCreated} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'Devs');
    await fireEvent.changeText(descriptionInput(), 'Comunidad');
    await submit();
    expect(
      screen.getByText('No se pudo crear el servidor. Intentá nuevamente.'),
    ).toBeOnTheScreen();
    expect(nameInput()).toHaveProp('value', 'Devs');
    expect(descriptionInput()).toHaveProp('value', 'Comunidad');
    expect(onCreated).not.toHaveBeenCalled();
    await submit();
    expect(screen.queryByTestId('create-server-submit-error')).toBeNull();
    expect(repository.createServer).toHaveBeenCalledTimes(2);
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('ejecuta cancelar sin crear un servidor', async () => {
    const repository = repositoryMock();
    const onCancel = jest.fn();
    await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} onCancel={onCancel} />
      </ToastProvider>,
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Cancelar'}));
    expect(onCancel).toHaveBeenCalledTimes(1);
    expect(repository.createServer).not.toHaveBeenCalled();
  });

  it('deshabilita Crear y Cancelar mientras la petición está pendiente', async () => {
    let resolveCreation!: (serverId: string) => void;
    const complete = () => resolveCreation('server-1');
    const repository = repositoryMock();
    repository.createServer.mockImplementation(
      () =>
        new Promise<string>(resolve => {
          resolveCreation = resolve;
        }),
    );
    const onCreated = jest.fn();
    const onCancel = jest.fn();
    await render(
      <ToastProvider>
        <CreateServerScreen
          repository={repository}
          onCreated={onCreated}
          onCancel={onCancel}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'Devs');
    let pending!: ReturnType<typeof submit>;
    await act(async () => {
      pending = submit();
    });
    await waitFor(() =>
      expect(repository.createServer).toHaveBeenCalledTimes(1),
    );
    expect(screen.getByTestId('create-server-submit-button')).toBeDisabled();
    expect(screen.getByRole('button', {name: 'Cancelar'})).toBeDisabled();
    expect(nameInput()).toHaveProp('editable', false);
    expect(descriptionInput()).toHaveProp('editable', false);
    await fireEvent.changeText(nameInput(), 'Nombre modificado');
    await fireEvent.changeText(descriptionInput(), 'Descripción modificada');
    expect(nameInput()).toHaveProp('value', 'Devs');
    expect(descriptionInput()).toHaveProp('value', '');
    expect(onCreated).not.toHaveBeenCalled();
    await act(async () => {
      complete();
      await pending;
    });
    expect(onCreated).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId('create-server-submit-button')).toBeEnabled();
    expect(nameInput()).toHaveProp('editable', true);
    expect(descriptionInput()).toHaveProp('editable', true);
  });

  it('ofrece elegir un ícono solo cuando hay repositorio de íconos', async () => {
    const repository = repositoryMock();
    const view = await render(
      <ToastProvider>
        <CreateServerScreen repository={repository} />
      </ToastProvider>,
    );
    expect(screen.queryByTestId('create-server-icon-picker')).toBeNull();
    view.unmount();

    await render(
      <ToastProvider>
        <CreateServerScreen
          repository={repository}
          iconRepository={{
            listIcons: jest.fn(),
            getIcon: jest.fn(),
            uploadIcon: jest.fn(),
            getUploadState: jest.fn(),
            updateCrop: jest.fn(),
            removeIcon: jest.fn(),
          }}
        />
      </ToastProvider>,
    );
    expect(screen.getByTestId('create-server-icon-picker')).toBeOnTheScreen();
  });
});
