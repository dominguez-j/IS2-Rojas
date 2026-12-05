import {fireEvent, render, screen} from '@testing-library/react-native';

import {NewDirectMessageModal} from '../view/NewDirectMessageModal';

async function renderModal(
  overrides: Partial<Parameters<typeof NewDirectMessageModal>[0]> = {},
) {
  const props: Parameters<typeof NewDirectMessageModal>[0] = {
    isSubmitting: false,
    error: null,
    onCancel: jest.fn(),
    onSubmit: jest.fn(),
    ...overrides,
  };
  await render(<NewDirectMessageModal {...props} />);
  return props;
}

describe('NewDirectMessageModal', () => {
  it('envía el username al confirmar', async () => {
    const props = await renderModal();

    await fireEvent.changeText(screen.getByTestId('new-dm-username'), 'fede');
    await fireEvent.press(screen.getByTestId('new-dm-submit'));

    expect(props.onSubmit).toHaveBeenCalledWith('fede');
  });

  it('no envía con el campo vacío', async () => {
    const props = await renderModal();

    await fireEvent.press(screen.getByTestId('new-dm-submit'));

    expect(props.onSubmit).not.toHaveBeenCalled();
  });

  it('muestra el error del servidor y lo limpia al escribir', async () => {
    const onClearError = jest.fn();
    await renderModal({
      error: 'No existe un usuario con ese nombre',
      onClearError,
    });

    expect(
      screen.getByText('No existe un usuario con ese nombre'),
    ).toBeOnTheScreen();

    await fireEvent.changeText(screen.getByTestId('new-dm-username'), 'f');

    expect(onClearError).toHaveBeenCalled();
  });

  it('no envía mientras está cargando', async () => {
    const props = await renderModal({isSubmitting: true});

    await fireEvent.changeText(screen.getByTestId('new-dm-username'), 'fede');
    await fireEvent.press(screen.getByTestId('new-dm-submit'));

    expect(props.onSubmit).not.toHaveBeenCalled();
  });
});
