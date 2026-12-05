import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useCreateServerViewModel() {
  const {submitError, setSubmitError} = useSubmitError(
    () => 'No se pudo crear el servidor. Intentá nuevamente.',
  );

  return {submitError, setSubmitError};
}
