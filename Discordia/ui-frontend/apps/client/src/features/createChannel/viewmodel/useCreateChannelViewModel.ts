import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useCreateChannelViewModel() {
  const {submitError, setSubmitError} = useSubmitError(
    () => 'No se pudo crear el canal. Intentá nuevamente.',
  );

  return {submitError, setSubmitError};
}
