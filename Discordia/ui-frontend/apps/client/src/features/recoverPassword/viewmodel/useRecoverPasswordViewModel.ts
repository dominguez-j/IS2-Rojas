import {useState} from 'react';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';

export function useRecoverPasswordViewModel() {
  const {submitError, setSubmitError} = useSubmitError();
  const [success, setSuccess] = useState(false);

  return {submitError, setSubmitError, success, setSuccess};
}
