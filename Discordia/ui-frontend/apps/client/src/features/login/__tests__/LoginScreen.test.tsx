import React from 'react';
import {
  fireEvent,
  render,
  screen,
  waitFor,
} from '@testing-library/react-native';

import {InvalidLoginCredentialsError} from '@discordia/contracts';
import {MockGoogleLoginRepository} from '../data/MockGoogleLoginRepository';
import type {GoogleIdTokenProvider} from '../model/GoogleLogin';
import {ToastProvider} from '@discordia/design-system';
import type {LoginRepository} from '../model/LoginRepository';
import {LoginScreen} from '../view/LoginScreen';

function getFirstButtonByName(name: string) {
  const [button] = screen.getAllByRole('button', {name});

  if (!button) {
    throw new Error(`No se encontró el botón "${name}".`);
  }

  return button;
}

describe('LoginScreen', () => {
  it('tocar la marca vuelve a la bienvenida', async () => {
    const onBrandPress = jest.fn();
    await render(
      <ToastProvider>
        <LoginScreen
          repository={{login: jest.fn()}}
          onBrandPress={onBrandPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(
      screen.getByRole('link', {name: 'Ir a la bienvenida'}),
    );

    expect(onBrandPress).toHaveBeenCalledTimes(1);
  });

  it('al agregar una cuenta, tocar la marca ejecuta la acción de inicio', async () => {
    const onBrandPress = jest.fn();
    const onCancel = jest.fn();
    await render(
      <ToastProvider>
        <LoginScreen
          repository={{login: jest.fn()}}
          onCancel={onCancel}
          brandAccessibilityLabel="Ir al inicio"
          onBrandPress={onBrandPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(screen.getByRole('link', {name: 'Ir al inicio'}));

    expect(onBrandPress).toHaveBeenCalledTimes(1);
    expect(onCancel).not.toHaveBeenCalled();
  });

  it('pide el segundo factor en lugar de entrar cuando la cuenta tiene 2FA', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue('two-factor-required'),
    };
    const onLoggedIn = jest.fn();
    const onTwoFactorRequired = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          onLoggedIn={onLoggedIn}
          onTwoFactorRequired={onTwoFactorRequired}
        />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'nova_user',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'Abcd1234',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    await waitFor(() => expect(onTwoFactorRequired).toHaveBeenCalled());
    expect(onLoggedIn).not.toHaveBeenCalled();
  });

  it('muestra los campos obligatorios sin enviar un formulario vacío', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onLoggedIn = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} onLoggedIn={onLoggedIn} />
      </ToastProvider>,
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(
      screen.getByText('Ingresá tu correo o nombre de usuario.'),
    ).toBeOnTheScreen();
    expect(screen.getByText('Ingresá tu contraseña.')).toBeOnTheScreen();
    expect(repository.login).not.toHaveBeenCalled();
    expect(onLoggedIn).not.toHaveBeenCalled();
  });

  it('muestra feedback de éxito cuando llega después del registro', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onRegistrationSuccessDismiss = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          registrationSuccess
          onRegistrationSuccessDismiss={onRegistrationSuccessDismiss}
        />
      </ToastProvider>,
    );

    expect(screen.getByTestId('registration-success-toast')).toBeOnTheScreen();
    expect(
      screen.getByText(
        '¡Tu cuenta se creó correctamente! Ya podés iniciar sesión.',
      ),
    ).toBeOnTheScreen();
  });

  it('muestra feedback al volver del envío de recuperación de contraseña y permite descartarlo', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onPasswordResetRequestedDismiss = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          passwordResetRequested
          onPasswordResetRequestedDismiss={onPasswordResetRequestedDismiss}
        />
      </ToastProvider>,
    );

    expect(
      screen.getByTestId('password-reset-requested-toast'),
    ).toBeOnTheScreen();
    expect(
      screen.getByText(
        'Si el correo está registrado, te enviaremos un enlace para restablecer tu contraseña.',
      ),
    ).toBeOnTheScreen();

    await fireEvent.press(
      screen.getByRole('button', {name: 'Cerrar notificación'}),
    );

    expect(onPasswordResetRequestedDismiss).toHaveBeenCalledTimes(1);
  });

  it('envía los datos escritos y avisa cuando el ingreso es exitoso', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onLoggedIn = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} onLoggedIn={onLoggedIn} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'ClaveDePrueba123',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(repository.login).toHaveBeenCalledTimes(1);
    expect(repository.login).toHaveBeenCalledWith({
      identifier: 'usuario@ejemplo.com',
      password: 'ClaveDePrueba123',
    });
    expect(onLoggedIn).toHaveBeenCalledTimes(1);
  });

  it('acepta el username como identificador de login', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'nova_user',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'ClaveDePrueba123',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(repository.login).toHaveBeenCalledWith({
      identifier: 'nova_user',
      password: 'ClaveDePrueba123',
    });
  });

  it('inicia sesión al presionar Enter en el campo de contraseña', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onLoggedIn = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} onLoggedIn={onLoggedIn} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'ClaveDePrueba123',
    );
    await fireEvent(
      screen.getByTestId('text-input-password-login-form'),
      'submitEditing',
      {nativeEvent: {text: 'ClaveDePrueba123'}},
    );

    await waitFor(() => expect(onLoggedIn).toHaveBeenCalledTimes(1));
    expect(repository.login).toHaveBeenCalledWith({
      identifier: 'usuario@ejemplo.com',
      password: 'ClaveDePrueba123',
    });
  });

  it('rechaza un identificador con sintaxis HTML antes de llamar al repository', async () => {
    const repository: LoginRepository = {login: jest.fn()};
    await render(
      <ToastProvider>
        <LoginScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      '<script>@example.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'Clave1234',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(
      screen.getByText('Ingresá un email o nombre de usuario válido.'),
    ).toBeOnTheScreen();
    expect(repository.login).not.toHaveBeenCalled();
  });

  it('recorta el email y conserva la contraseña exactamente como fue escrita', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const password = "Abcd1234' OR '1'='1";
    await render(
      <ToastProvider>
        <LoginScreen repository={repository} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      '  usuario@ejemplo.com  ',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      password,
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(repository.login).toHaveBeenCalledWith({
      identifier: 'usuario@ejemplo.com',
      password,
    });
  });

  it('oculta detalles de un error inesperado y permite reintentar', async () => {
    const repository: LoginRepository = {
      login: jest
        .fn()
        .mockRejectedValueOnce(new Error('SQLSTATE secret detail'))
        .mockResolvedValueOnce(undefined),
    };
    const onLoggedIn = jest.fn();
    await render(
      <ToastProvider>
        <LoginScreen repository={repository} onLoggedIn={onLoggedIn} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'Abcd1234',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(
      screen.getByText(
        'Ocurrió un error inesperado. Intentá de nuevo más tarde.',
      ),
    ).toBeOnTheScreen();
    expect(screen.queryByText('SQLSTATE secret detail')).toBeNull();
    expect(onLoggedIn).not.toHaveBeenCalled();

    await fireEvent.press(screen.getByTestId('login-form-submit-button'));
    await waitFor(() => expect(onLoggedIn).toHaveBeenCalledTimes(1));
    expect(repository.login).toHaveBeenCalledTimes(2);
    expect(screen.queryByTestId('login-submit-error')).toBeNull();
  });

  it('muestra el error de credenciales y no permite avanzar', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockRejectedValue(new InvalidLoginCredentialsError()),
    };
    const onLoggedIn = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} onLoggedIn={onLoggedIn} />
      </ToastProvider>,
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-identifier-login-form'),
      'usuario@ejemplo.com',
    );
    await fireEvent.changeText(
      screen.getByTestId('text-input-password-login-form'),
      'ClaveIncorrecta123',
    );
    await fireEvent.press(screen.getByTestId('login-form-submit-button'));

    expect(
      screen.getByText('El email o la contraseña son inválidos'),
    ).toBeOnTheScreen();
    expect(repository.login).toHaveBeenCalledTimes(1);
    expect(onLoggedIn).not.toHaveBeenCalled();
    expect(screen.getByTestId('login-form-submit-button')).toBeOnTheScreen();
  });

  it('permite mostrar y ocultar la contraseña', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };

    await render(
      <ToastProvider>
        <LoginScreen repository={repository} />
      </ToastProvider>,
    );

    const passwordInput = screen.getByTestId('text-input-password-login-form');
    expect(passwordInput.props.secureTextEntry).toBe(true);

    await fireEvent.press(getFirstButtonByName('Mostrar contraseña'));
    expect(passwordInput.props.secureTextEntry).toBe(false);

    await fireEvent.press(getFirstButtonByName('Ocultar contraseña'));
    expect(passwordInput.props.secureTextEntry).toBe(true);
  });

  it('ejecuta onRegisterPress desde el footer', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onRegisterPress = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          onRegisterPress={onRegisterPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(screen.getByRole('button', {name: 'Crear cuenta'}));

    expect(onRegisterPress).toHaveBeenCalled();
  });

  it('no muestra el botón de Google si no hay client ID configurado', async () => {
    const repository: LoginRepository = {login: jest.fn()};
    const provider: GoogleIdTokenProvider = {
      isAvailable: false,
      isReady: false,
      requestIdToken: jest.fn(),
    };

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          google={{provider, repository: new MockGoogleLoginRepository()}}
        />
      </ToastProvider>,
    );

    expect(screen.queryByText('Continuar con Google')).toBeNull();
  });

  it('mientras el back no esté listo avisa que use email y contraseña', async () => {
    const repository: LoginRepository = {login: jest.fn()};
    const onLoggedIn = jest.fn();
    const provider: GoogleIdTokenProvider = {
      isAvailable: true,
      isReady: true,
      requestIdToken: jest.fn().mockResolvedValue('id-token'),
    };

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          onLoggedIn={onLoggedIn}
          google={{provider, repository: new MockGoogleLoginRepository()}}
        />
      </ToastProvider>,
    );
    await fireEvent.press(
      screen.getByRole('button', {name: 'Continuar con Google'}),
    );

    expect(await screen.findByTestId('login-google-error')).toBeOnTheScreen();
    expect(screen.getByText(/todavía no está disponible/)).toBeOnTheScreen();
    expect(onLoggedIn).not.toHaveBeenCalled();
  });

  it('ejecuta onForgotPasswordPress cuando se presiona el enlace', async () => {
    const repository: LoginRepository = {
      login: jest.fn().mockResolvedValue(undefined),
    };
    const onForgotPasswordPress = jest.fn();

    await render(
      <ToastProvider>
        <LoginScreen
          repository={repository}
          onForgotPasswordPress={onForgotPasswordPress}
        />
      </ToastProvider>,
    );

    await fireEvent.press(
      screen.getByRole('button', {name: 'Olvidaste tu contraseña'}),
    );

    expect(onForgotPasswordPress).toHaveBeenCalled();
  });
});
