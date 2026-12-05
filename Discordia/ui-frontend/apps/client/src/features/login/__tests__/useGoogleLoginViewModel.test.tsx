import {act, renderHook} from '@testing-library/react-native';

import {
  GoogleLoginRejectedError,
  GoogleLoginUnavailableError,
  type GoogleIdTokenProvider,
  type GoogleLoginRepository,
} from '../model/GoogleLogin';
import {useGoogleLoginViewModel} from '../viewmodel/useGoogleLoginViewModel';

function makeProvider(
  requestIdToken: GoogleIdTokenProvider['requestIdToken'],
): GoogleIdTokenProvider {
  return {isAvailable: true, isReady: true, requestIdToken};
}

function makeRepository(
  loginWithGoogle: GoogleLoginRepository['loginWithGoogle'] = jest
    .fn()
    .mockResolvedValue(undefined),
): GoogleLoginRepository {
  return {loginWithGoogle};
}

describe('useGoogleLoginViewModel', () => {
  it('canjea el idToken de Google y avisa que ingresó', async () => {
    const provider = makeProvider(jest.fn().mockResolvedValue('id-token'));
    const repository = makeRepository();
    const onLoggedIn = jest.fn();
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, repository, onLoggedIn),
    );

    await act(async () => {
      await result.current.signIn();
    });

    expect(repository.loginWithGoogle).toHaveBeenCalledWith('id-token');
    expect(onLoggedIn).toHaveBeenCalled();
    expect(result.current.error).toBeNull();
    expect(result.current.isSubmitting).toBe(false);
  });

  it('si la persona cancela en Google no llama al repository ni muestra error', async () => {
    const provider = makeProvider(jest.fn().mockResolvedValue(null));
    const repository = makeRepository();
    const onLoggedIn = jest.fn();
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, repository, onLoggedIn),
    );

    await act(async () => {
      await result.current.signIn();
    });

    expect(repository.loginWithGoogle).not.toHaveBeenCalled();
    expect(onLoggedIn).not.toHaveBeenCalled();
    expect(result.current.error).toBeNull();
  });

  it('si Google no responde sugiere ingresar con email y contraseña', async () => {
    const provider = makeProvider(
      jest.fn().mockRejectedValue(new GoogleLoginUnavailableError()),
    );
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, makeRepository()),
    );

    await act(async () => {
      await result.current.signIn();
    });

    expect(result.current.error).toMatch(/email y contraseña/);
  });

  it('si el gateway rechaza la cuenta de Google muestra ese motivo', async () => {
    const provider = makeProvider(jest.fn().mockResolvedValue('id-token'));
    const repository = makeRepository(
      jest.fn().mockRejectedValue(new GoogleLoginRejectedError()),
    );
    const onLoggedIn = jest.fn();
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, repository, onLoggedIn),
    );

    await act(async () => {
      await result.current.signIn();
    });

    expect(result.current.error).toBe(
      'No pudimos validar tu cuenta de Google.',
    );
    expect(onLoggedIn).not.toHaveBeenCalled();
  });

  it('ante un error inesperado muestra un mensaje genérico', async () => {
    const provider = makeProvider(jest.fn().mockResolvedValue('id-token'));
    const repository = makeRepository(
      jest.fn().mockRejectedValue(new Error('boom')),
    );
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, repository),
    );

    await act(async () => {
      await result.current.signIn();
    });

    expect(result.current.error).toBe(
      'No se pudo iniciar sesión con Google. Intentá nuevamente.',
    );
  });

  it('clearError limpia el error al cerrar el toast', async () => {
    const provider = makeProvider(
      jest.fn().mockRejectedValue(new GoogleLoginUnavailableError()),
    );
    const {result} = await renderHook(() =>
      useGoogleLoginViewModel(provider, makeRepository()),
    );

    await act(async () => {
      await result.current.signIn();
    });
    await act(async () => {
      result.current.clearError();
    });

    expect(result.current.error).toBeNull();
  });
});
