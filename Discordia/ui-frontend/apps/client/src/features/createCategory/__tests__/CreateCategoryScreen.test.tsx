import {fireEvent, render, screen} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {CreateCategoryRepository} from '../model/CreateCategoryRepository';
import {CreateCategoryScreen} from '../view/CreateCategoryScreen';

const nameInput = () =>
  screen.getByTestId('text-input-name-create-category-form');
const submit = () =>
  fireEvent.press(screen.getByTestId('create-category-submit-button'));

function repositoryMock(): jest.Mocked<CreateCategoryRepository> {
  return {createCategory: jest.fn().mockResolvedValue(undefined)};
}

describe('CreateCategoryScreen', () => {
  it('conecta el error de Zod y no envía un nombre vacío', async () => {
    const repository = repositoryMock();
    await render(
      <ToastProvider>
        <CreateCategoryScreen serverId="server-1" repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '');
    await submit();
    expect(
      screen.getByText('El nombre de la categoría no puede estar vacío'),
    ).toBeOnTheScreen();
    expect(repository.createCategory).not.toHaveBeenCalled();
  });

  it('envía el nombre recortado y notifica la creación', async () => {
    const repository = repositoryMock();
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateCategoryScreen
          serverId="server-1"
          repository={repository}
          onCreated={onCreated}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), '  comunidad  ');
    await submit();
    expect(repository.createCategory).toHaveBeenCalledWith(
      'server-1',
      'comunidad',
    );
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('conserva el valor y permite reintentar tras un error', async () => {
    const repository = repositoryMock();
    repository.createCategory.mockRejectedValueOnce(
      new Error('Backend unavailable'),
    );
    const onCreated = jest.fn();
    await render(
      <ToastProvider>
        <CreateCategoryScreen
          serverId="server-1"
          repository={repository}
          onCreated={onCreated}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(nameInput(), 'comunidad');
    await submit();
    expect(
      screen.getByText('No se pudo crear la categoría. Intentá nuevamente.'),
    ).toBeOnTheScreen();
    expect(nameInput()).toHaveProp('value', 'comunidad');
    expect(onCreated).not.toHaveBeenCalled();
    await submit();
    expect(repository.createCategory).toHaveBeenCalledTimes(2);
    expect(onCreated).toHaveBeenCalledTimes(1);
  });

  it('ejecuta cancelar sin crear una categoría', async () => {
    const repository = repositoryMock();
    const onCancel = jest.fn();
    await render(
      <ToastProvider>
        <CreateCategoryScreen
          serverId="server-1"
          repository={repository}
          onCancel={onCancel}
        />
      </ToastProvider>,
    );
    await fireEvent.press(screen.getByRole('button', {name: 'Cancelar'}));
    expect(onCancel).toHaveBeenCalledTimes(1);
    expect(repository.createCategory).not.toHaveBeenCalled();
  });
});
