import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useForgotPasswordViewModel() {
  const {submitError, setSubmitError} = useSubmitError();

  return {submitError, setSubmitError};
}
