import {act, renderHook} from '@testing-library/react-native';

import {InvalidLoginCredentialsError} from '@discordia/contracts';

import {useLoginViewModel} from '../viewmodel/useLoginViewModel';

describe('useLoginViewModel', () => {
  it('comienza sin error de envío', async () => {
    const {result} = await renderHook(() => useLoginViewModel());

    expect(result.current.submitError).toBeNull();
  });

  it('traduce credenciales inválidas al mensaje del error', async () => {
    const {result} = await renderHook(() => useLoginViewModel());

    await act(async () => {
      result.current.setSubmitError(new InvalidLoginCredentialsError());
    });

    expect(result.current.submitError).toBe(
      'El email o la contraseña son inválidos',
    );
  });

  it('usa un mensaje seguro para errores inesperados y permite limpiarlo', async () => {
    const {result} = await renderHook(() => useLoginViewModel());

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
