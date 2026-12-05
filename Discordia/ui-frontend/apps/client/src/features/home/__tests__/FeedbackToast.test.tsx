import {act, fireEvent, render, screen} from '@testing-library/react-native';

import {FeedbackToast} from '@discordia/design-system';

describe('FeedbackToast', () => {
  afterEach(() => {
    jest.useRealTimers();
  });

  it('muestra el mensaje y solicita cerrarse después de su duración', async () => {
    jest.useFakeTimers();
    const onDismiss = jest.fn();

    await render(
      <FeedbackToast
        visible
        message="No se pudieron cargar los servidores"
        durationMs={4000}
        onDismiss={onDismiss}
        testID="feedback-toast"
      />,
    );

    expect(screen.getByTestId('feedback-toast')).toBeOnTheScreen();
    expect(
      screen.getByText('No se pudieron cargar los servidores'),
    ).toBeOnTheScreen();

    await act(async () => {
      jest.advanceTimersByTime(4000);
    });

    expect(onDismiss).toHaveBeenCalledTimes(1);
  });

  it('admite mensajes de éxito y permanece oculto cuando visible es falso', async () => {
    const onDismiss = jest.fn();

    await render(
      <FeedbackToast
        visible={false}
        tone="success"
        message="Cambios guardados."
        onDismiss={onDismiss}
        testID="feedback-toast"
      />,
    );

    expect(screen.queryByTestId('feedback-toast')).toBeNull();
    expect(onDismiss).not.toHaveBeenCalled();
  });

  it.each([
    ['error', 'Error'],
    ['success', 'Éxito'],
  ] as const)('muestra el icono semántico para %s', async (tone, iconLabel) => {
    await render(
      <FeedbackToast
        visible
        tone={tone}
        message="Operación completada"
        onDismiss={jest.fn()}
        testID="feedback-toast"
      />,
    );

    expect(screen.getByTestId('feedback-toast')).toBeOnTheScreen();
    expect(screen.getByText('Operación completada')).toBeOnTheScreen();
    expect(screen.getByLabelText(iconLabel)).toBeOnTheScreen();
  });

  it('permite cerrar el toast manualmente', async () => {
    const onDismiss = jest.fn();
    await render(
      <FeedbackToast
        visible
        message="No se pudo completar la operación"
        onDismiss={onDismiss}
        testID="feedback-toast"
      />,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Cerrar notificación'}),
    );

    expect(onDismiss).toHaveBeenCalledTimes(1);
  });
});
