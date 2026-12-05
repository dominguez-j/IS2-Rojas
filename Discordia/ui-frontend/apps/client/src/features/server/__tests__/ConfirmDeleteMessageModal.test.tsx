import {fireEvent, render, screen} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ChatMessage} from '../model/ServerModel';
import {ConfirmDeleteMessageModal} from '../view/ConfirmDeleteMessageModal';

const message: ChatMessage = {
  id: 'm1',
  authorId: 'lucia',
  authorName: 'Lucía',
  authorInitials: 'LU',
  authorColor: '#3B82F6',
  isCurrentUser: true,
  text: 'mensaje a borrar',
  time: '10:00',
};

async function renderModal(
  overrides: Partial<Parameters<typeof ConfirmDeleteMessageModal>[0]> = {},
) {
  const onConfirm = jest.fn();
  const onCancel = jest.fn();
  const onErrorDismiss = jest.fn();
  await render(
    <ToastProvider>
      <ConfirmDeleteMessageModal
        message={message}
        isDeleting={false}
        onConfirm={onConfirm}
        onCancel={onCancel}
        onErrorDismiss={onErrorDismiss}
        {...overrides}
      />
    </ToastProvider>,
  );
  return {onConfirm, onCancel, onErrorDismiss};
}

describe('ConfirmDeleteMessageModal', () => {
  it('no renderiza nada sin mensaje', async () => {
    await render(
      <ToastProvider>
        <ConfirmDeleteMessageModal
          message={null}
          isDeleting={false}
          onConfirm={jest.fn()}
          onCancel={jest.fn()}
          onErrorDismiss={jest.fn()}
        />
      </ToastProvider>,
    );

    expect(screen.queryByTestId('confirm-delete-message-modal')).toBeNull();
  });

  it('muestra el autor, el contenido y pregunta antes de borrar', async () => {
    await renderModal();

    expect(
      screen.getByText('¿Eliminar el mensaje de Lucía?'),
    ).toBeOnTheScreen();
    expect(screen.getByText('mensaje a borrar')).toBeOnTheScreen();
  });

  it('confirma y cancela desde sus botones', async () => {
    const {onConfirm, onCancel} = await renderModal();

    await fireEvent.press(
      screen.getByTestId('confirm-delete-message-modal-confirm'),
    );
    expect(onConfirm).toHaveBeenCalledTimes(1);

    await fireEvent.press(
      screen.getByTestId('confirm-delete-message-modal-cancel'),
    );
    expect(onCancel).toHaveBeenCalledTimes(1);
  });

  it('muestra el error del borrado dentro del modal', async () => {
    await renderModal({error: 'No se pudo borrar el mensaje.'});

    expect(
      screen.getByTestId('confirm-delete-message-modal-error'),
    ).toBeOnTheScreen();
    expect(screen.getByText('No se pudo borrar el mensaje.')).toBeOnTheScreen();
  });
});
