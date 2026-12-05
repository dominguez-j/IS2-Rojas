import React from 'react';
import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {EmailAlreadyExistsError} from '@discordia/contracts';
import {ToastProvider} from '@discordia/design-system';
import type {RegisterRepository} from '../model/RegisterRepository';
import {RegisterScreen} from '../view/RegisterScreen';

function getFirstButtonByName(name: string) {
  const [button] = screen.getAllByRole('button', {name});

  if (!button) {
    throw new Error(`No se encontró el botón "${name}".`);
  }

  return button;
}

async function renderScreen(onRegistered?: () => void) {
  const repository: RegisterRepository = {
    register: jest.fn().mockResolvedValue(undefined),
  };

  await render(
    <ToastProvider>
      <RegisterScreen repository={repository} onRegistered={onRegistered} />
    </ToastProvider>,
  );

  return repository;
}

describe('RegisterScreen', () => {
  it('tocar la marca vuelve a la bienvenida', async () => {
    const onBrandPress = jest.fn();
    await render(
      <ToastProvider>
        <RegisterScreen
          repository={{register: jest.fn()}}
          onBrandPress={onBrandPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(
      screen.getByRole('link', {name: 'Ir a la bienvenida'}),
    );

    expect(onBrandPress).toHaveBeenCalledTimes(1);
  });

  it('permite mostrar y ocultar la contraseña', async () => {
    await renderScreen();

    const passwordInput = screen.getByTestId(
      'text-input-password-register-form',
    );
    expect(passwordInput.props.secureTextEntry).toBe(true);

    await fireEvent.press(getFirstButtonByName('Mostrar contraseña'));
    expect(passwordInput.props.secureTextEntry).toBe(false);

    await fireEvent.press(getFirstButtonByName('Ocultar contraseña'));
    expect(passwordInput.props.secureTextEntry).toBe(true);
  });

  it('muestra el error puntual del nombre de usuario al salir del campo', async () => {
    await renderScreen();

    const input = screen.getByTestId('text-input-username-register-form');
    await fireEvent.changeText(input, 'n');
    await fireEvent(input, 'blur');

    expect(
      screen.getByText(
        'El nombre de usuario es demasiado corto: necesita al menos 2 caracteres.',
      ),
    ).toBeOnTheScreen();
  });

  it('muestra un error cuando las contraseñas no coinciden', async () => {
    await renderScreen();

    await fireEvent.changeText(
      screen.getByTestId('text-input-password-register-form'),
      'Abcd1234',
    );
    const confirmation = screen.getByTestId(
      'text-input-repeat-password-register-form',
    );
    await fireEvent.changeText(confirmation, 'Otra1234');
    await fireEvent(confirmation, 'blur');

    expect(screen.getByText('Las contraseñas no coinciden.')).toBeOnTheScreen();
  });

  it('envía datos válidos y avisa cuando el registro termina', async () => {
    const onRegistered = jest.fn();
    const repository = await renderScreen(onRegistered);

    await fireEvent.changeText(
      screen.getByTestId('text-input-username-register-form'),
      'nova_user',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-email-register-form'),
      'vos@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-register-form'),
      'Abcd1234',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-repeat-password-register-form'),
      'Abcd1234',
    );
    await fireEvent.press(screen.getByTestId('register-form-submit-button'));

    await waitFor(() => expect(onRegistered).toHaveBeenCalledTimes(1));
    expect(repository.register).toHaveBeenCalledWith({
      username: 'nova_user',
      email: 'vos@ejemplo.com',
      password: 'Abcd1234',
    });
  });

  it('bloquea el envío de una contraseña débil aunque la confirmación coincida', async () => {
    const repository = await renderScreen();
    await fireEvent.changeText(
      screen.getByTestId('text-input-username-register-form'),
      'nova_user',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-email-register-form'),
      'vos@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-register-form'),
      'abcdefgh',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-repeat-password-register-form'),
      'abcdefgh',
    );
    await fireEvent.press(screen.getByTestId('register-form-submit-button'));

    expect(repository.register).not.toHaveBeenCalled();
  });

  it('muestra un conflicto de email y permite reintentar sin perder los datos', async () => {
    const repository = await renderScreen();
    (repository.register as jest.Mock)
      .mockRejectedValueOnce(new EmailAlreadyExistsError())
      .mockResolvedValueOnce(undefined);
    await fireEvent.changeText(
      screen.getByTestId('text-input-username-register-form'),
      'nova_user',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-email-register-form'),
      'vos@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-register-form'),
      'Abcd1234',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-repeat-password-register-form'),
      'Abcd1234',
    );
    await fireEvent.press(screen.getByTestId('register-form-submit-button'));

    expect(
      screen.getByText('El email indicado ya está registrado'),
    ).toBeOnTheScreen();
    expect(screen.getByTestId('register-submit-error')).toBeOnTheScreen();
    expect(screen.getByTestId('text-input-email-register-form')).toHaveProp(
      'value',
      'vos@ejemplo.com',
    );

    await fireEvent.press(screen.getByTestId('register-form-submit-button'));
    await waitFor(() => expect(repository.register).toHaveBeenCalledTimes(2));
    expect(screen.queryByTestId('register-submit-error')).toBeNull();
  });
});
