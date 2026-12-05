import {ApiError} from '@discordia/api-client';
import {InvalidLoginCredentialsError} from '@discordia/contracts';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {useCallback, useState} from 'react';

function isGatewayUnavailable(error: unknown): boolean {
  return (
    (error instanceof ApiError && error.status >= 500) ||
    error instanceof TypeError
  );
}

export function useLoginViewModel() {
  const {submitError, setSubmitError: setMappedError} = useSubmitError(
    error => {
      if (error instanceof InvalidLoginCredentialsError) {
        return error.message;
      }
      return null;
    },
  );

  const [gatewayUnavailable, setGatewayUnavailable] = useState(false);
  const setSubmitError = useCallback(
    (error: unknown) => {
      if (isGatewayUnavailable(error)) {
        setGatewayUnavailable(true);
        setMappedError(null);
        return;
      }
      setGatewayUnavailable(false);
      setMappedError(error);
    },
    [setMappedError],
  );
  const retryGateway = useCallback(() => {
    setGatewayUnavailable(false);
    setMappedError(null);
  }, [setMappedError]);

  return {submitError, setSubmitError, gatewayUnavailable, retryGateway};
}
