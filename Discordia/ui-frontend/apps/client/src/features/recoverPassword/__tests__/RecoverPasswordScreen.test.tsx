import React from 'react';
import {
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from '@testing-library/react-native';

import {ToastProvider} from '@discordia/design-system';

import type {RecoverPasswordRepository} from '../model/RecoverPasswordRepository';
import {RecoverPasswordScreen} from '../view/RecoverPasswordScreen';

async function renderScreen(token: string, onSuccess?: () => void) {
  const repository: RecoverPasswordRepository = {
    recoverPassword: jest.fn().mockResolvedValue(undefined),
  };

  await render(
    <ToastProvider>
      <RecoverPasswordScreen
        repository={repository}
        token={token}
        onSuccess={onSuccess}
      />
    </ToastProvider>,
  );

  return repository;
}

describe('RecoverPasswordScreen', () => {
  it('muestra los campos de nueva contraseña, confirmar y botón de envío', async () => {
    await renderScreen('mi-token');

    expect(
      screen.queryByTestId('text-input-token-recover-password-form'),
    ).toBeNull();
    expect(
      screen.getByTestId('text-input-new-password-recover-password-form'),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('text-input-confirm-password-recover-password-form'),
    ).toBeOnTheScreen();
    expect(
      screen.getByTestId('recover-password-form-submit-button'),
    ).toBeOnTheScreen();
  });

  it('envía la nueva contraseña con el token de la URL y muestra éxito', async () => {
    const onSuccess = jest.fn();
    const repository = await renderScreen('mi-token', onSuccess);

    await fireEvent.changeText(
      screen.getByTestId('text-input-new-password-recover-password-form'),
      'Abcd1234',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-confirm-password-recover-password-form'),
      'Abcd1234',
    );
    await fireEvent.press(
      screen.getByTestId('recover-password-form-submit-button'),
    );

    expect(repository.recoverPassword).toHaveBeenCalledTimes(1);
    expect(repository.recoverPassword).toHaveBeenCalledWith({
      token: 'mi-token',
      newPassword: 'Abcd1234',
    });
    await waitFor(() => expect(onSuccess).toHaveBeenCalledTimes(1));
    expect(
      screen.getByTestId('recover-password-success-toast'),
    ).toBeOnTheScreen();
    expect(
      within(screen.getByTestId('recover-password-success-toast')).getByText(
        'Tu contraseña fue actualizada correctamente.',
      ),
    ).toBeOnTheScreen();
  });

  it('rechaza si las contraseñas no coinciden', async () => {
    const repository: RecoverPasswordRepository = {recoverPassword: jest.fn()};
    await render(
      <ToastProvider>
        <RecoverPasswordScreen repository={repository} token="mi-token" />
      </ToastProvider>,
    );

    await fireEvent.changeText(
      screen.getByTestId('text-input-new-password-recover-password-form'),
      'Abcd1234',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-confirm-password-recover-password-form'),
      'Otra1234',
    );
    await fireEvent.press(
      screen.getByTestId('recover-password-form-submit-button'),
    );

    expect(repository.recoverPassword).not.toHaveBeenCalled();
    expect(screen.getByText('Las contraseñas no coinciden.')).toBeOnTheScreen();
  });

  it('rechaza contraseñas demasiado cortas antes de llamar al repository', async () => {
    const repository: RecoverPasswordRepository = {recoverPassword: jest.fn()};
    await render(
      <ToastProvider>
        <RecoverPasswordScreen repository={repository} token="mi-token" />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-new-password-recover-password-form'),
      'abc',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-confirm-password-recover-password-form'),
      'abc',
    );
    await fireEvent.press(
      screen.getByTestId('recover-password-form-submit-button'),
    );

    expect(repository.recoverPassword).not.toHaveBeenCalled();
  });

  it('ejecuta onLoginPress desde el footer de éxito', async () => {
    const repository: RecoverPasswordRepository = {
      recoverPassword: jest.fn().mockResolvedValue(undefined),
    };
    const onLoginPress = jest.fn();

    await render(
      <ToastProvider>
        <RecoverPasswordScreen
          repository={repository}
          token="mi-token"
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
