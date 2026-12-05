import {useCallback, useMemo, useState} from 'react';
import {DeviceAccountError} from '@discordia/contracts';

/**
 * Hook genérico para manejar errores de submit en formularios.
 *
 * Elimina la duplicación de {submitError, setSubmitError} en los viewmodels
 * de autenticación y creación. Acepta un errorMap opcional para mapear
 * errores de dominio específicos a mensajes personalizados.
 */
export function useSubmitError(errorMap?: (error: unknown) => string | null) {
  const [submitError, setSubmitError] = useState<string | null>(null);

  const setRealError = useCallback(
    (error: unknown) => {
      if (error instanceof DeviceAccountError) {
        setSubmitError(error.message);
        return;
      }
      if (
        error === null ||
        (error instanceof Error && error.name === 'AbortError')
      ) {
        setSubmitError(null);
        return;
      }
      setSubmitError(
        errorMap?.(error) ??
          'Ocurrió un error inesperado. Intentá de nuevo más tarde.',
      );
    },
    [errorMap],
  );

  return useMemo(
    () => ({
      submitError,
      setSubmitError: setRealError,
    }),
    [submitError, setRealError],
  );
}
