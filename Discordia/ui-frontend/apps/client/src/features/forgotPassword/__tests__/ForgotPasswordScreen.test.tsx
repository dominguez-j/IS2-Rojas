import React from 'react';
import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {ForgotPasswordRepository} from '../model/ForgotPasswordRepository';
import {ForgotPasswordScreen} from '../view/ForgotPasswordScreen';

async function renderScreen(onSuccess?: () => void) {
  const repository: ForgotPasswordRepository = {
    forgotPassword: jest.fn().mockResolvedValue(undefined),
  };

  await render(
    <ToastProvider>
      <ForgotPasswordScreen repository={repository} onSuccess={onSuccess} />
    </ToastProvider>,
  );

  return repository;
}

describe('ForgotPasswordScreen', () => {
  it('muestra el campo de email y el botón de envío', async () => {
    await renderScreen();

    expect(
      screen.getByTestId('text-input-email-forgot-password-form'),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('forgot-password-form-submit-button'),
    ).toBeOnTheScreen();
  });

  it('envía los datos escritos y avisa cuando el proceso es exitoso', async () => {
    const onSuccess = jest.fn();
    const repository = await renderScreen(onSuccess);

    await fireEvent.changeText(
      screen.getByTestId('text-input-email-forgot-password-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.press(
      screen.getByTestId('forgot-password-form-submit-button'),
    );

    expect(repository.forgotPassword).toHaveBeenCalledTimes(1);
    expect(repository.forgotPassword).toHaveBeenCalledWith({
      email: 'usuario@ejemplo.com',
    });
    await waitFor(() => expect(onSuccess).toHaveBeenCalledTimes(1));
  });

  it('muestra el error inesperado en un toast descartable', async () => {
    const repository: ForgotPasswordRepository = {
      forgotPassword: jest.fn().mockRejectedValue(new Error('detalle interno')),
    };
    await render(
      <ToastProvider>
        <ForgotPasswordScreen repository={repository} />
      </ToastProvider>,
    );

    await fireEvent.changeText(
      screen.getByTestId('text-input-email-forgot-password-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.press(
      screen.getByTestId('forgot-password-form-submit-button'),
    );

    expect(
      screen.getByTestId('forgot-password-submit-error'),
    ).toBeOnTheScreen();
    expect(
      screen.getByText(
        'Ocurrió un error inesperado. Intentá de nuevo más tarde.',
      ),
    ).toBeOnTheScreen();
    expect(screen.queryByText('detalle interno')).toBeNull();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Cerrar notificación'}),
    );
    expect(screen.queryByTestId('forgot-password-submit-error')).toBeNull();
  });

  it('rechaza un email con sintaxis inválida antes de llamar al repository', async () => {
    const repository: ForgotPasswordRepository = {forgotPassword: jest.fn()};
    await render(
      <ToastProvider>
        <ForgotPasswordScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-email-forgot-password-form'),
      '<script>@example.com',
    );
    await fireEvent.press(
      screen.getByTestId('forgot-password-form-submit-button'),
    );

    expect(
      screen.getByText('El email no tiene un formato válido'),
    ).toBeOnTheScreen();
    expect(repository.forgotPassword).not.toHaveBeenCalled();
  });

  it('recorta el email antes de llamar al repository', async () => {
    const repository = await renderScreen();

    await fireEvent.changeText(
      screen.getByTestId('text-input-email-forgot-password-form'),
      '  usuario@ejemplo.com  ',
    );
    await fireEvent.press(
      screen.getByTestId('forgot-password-form-submit-button'),
    );

    expect(repository.forgotPassword).toHaveBeenCalledWith({
      email: 'usuario@ejemplo.com',
    });
  });

  it('ejecuta onLoginPress desde el footer', async () => {
    const repository: ForgotPasswordRepository = {
      forgotPassword: jest.fn().mockResolvedValue(undefined),
    };
    const onLoginPress = jest.fn();

    await render(
      <ToastProvider>
        <ForgotPasswordScreen
          repository={repository}
          onLoginPress={onLoginPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Volver al inicio de sesión'}),
    );

    expect(onLoginPress).toHaveBeenCalled();
  });
});
