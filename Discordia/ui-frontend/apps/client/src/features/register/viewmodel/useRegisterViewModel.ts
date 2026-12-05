import {
  EmailAlreadyExistsError,
  UsernameAlreadyExistsError,
} from '@discordia/contracts';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useRegisterViewModel() {
  const {submitError, setSubmitError} = useSubmitError(error => {
    if (
      error instanceof EmailAlreadyExistsError ||
      error instanceof UsernameAlreadyExistsError
    ) {
      return error.message;
    }
    return null;
  });

  return {submitError, setSubmitError};
}
