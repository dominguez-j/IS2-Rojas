import {act, renderHook} from '@testing-library/react-native';

import {useForgotPasswordViewModel} from '../viewmodel/useForgotPasswordViewModel';

describe('useForgotPasswordViewModel', () => {
  it('comienza sin error de envío', async () => {
    const {result} = await renderHook(() => useForgotPasswordViewModel());

    expect(result.current.submitError).toBeNull();
  });

  it('usa un mensaje seguro para errores inesperados y permite limpiarlo', async () => {
    const {result} = await renderHook(() => useForgotPasswordViewModel());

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
