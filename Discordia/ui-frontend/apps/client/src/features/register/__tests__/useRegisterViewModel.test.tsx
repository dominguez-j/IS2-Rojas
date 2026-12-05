import {act, renderHook} from '@testing-library/react-native';

import {
  EmailAlreadyExistsError,
  UsernameAlreadyExistsError,
} from '@discordia/contracts';

import {useRegisterViewModel} from '../viewmodel/useRegisterViewModel';

describe('useRegisterViewModel', () => {
  it.each([
    [new EmailAlreadyExistsError(), 'El email indicado ya está registrado'],
    [
      new UsernameAlreadyExistsError(),
      'El nombre de usuario indicado ya está registrado',
    ],
  ])('traduce errores conocidos del registro', async (error, message) => {
    const {result} = await renderHook(() => useRegisterViewModel());

    await act(async () => {
      result.current.setSubmitError(error);
    });

    expect(result.current.submitError).toBe(message);
  });

  it('usa un mensaje seguro para errores inesperados y permite limpiarlo', async () => {
    const {result} = await renderHook(() => useRegisterViewModel());

    await act(async () => {
      result.current.setSubmitError(new Error('detalle interno'));
    });
    expect(result.current.submitError).toBe(
      'Ocurrió un error inesperado. Intentá de nuevo más tarde.',
    );

    await act(async () => {
      result.current.setSubmitError(null);
    });
    expect(result.current.submitError).toBeNull();
  });
});
