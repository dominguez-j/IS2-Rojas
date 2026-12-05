import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useCreateCategoryViewModel() {
  const {submitError, setSubmitError} = useSubmitError(
    () => 'No se pudo crear la categoría. Intentá nuevamente.',
  );

  return {submitError, setSubmitError};
}
