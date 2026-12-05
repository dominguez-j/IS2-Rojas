import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback, useState} from 'react';
import {useForm} from 'react-hook-form';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  PinInvalidTwoFactorCodeError,
  PinRequiresPasswordError,
  PinSetupSchema,
  PinWrongPasswordError,
  TwoFactorCodeRequiredError,
  type PinSetupModel,
  type PinSetupRepository,
} from '../model/DevicePinModel';

const KNOWN_ERRORS = [PinRequiresPasswordError];

function knownErrorMessage(error: unknown): string | null {
  return KNOWN_ERRORS.some(known => error instanceof known)
    ? (error as Error).message
    : null;
}

/**
 * Configurar un PIN pide la contraseña actual. El campo del código 2FA aparece recién cuando
 * user-service responde que la cuenta lo tiene, para no pedírselo a quien no lo usa.
 */
export function usePinSetupViewModel({
  repository,
  onConfigured,
}: {
  repository: PinSetupRepository;
  onConfigured?: () => void;
}) {
  const {submitError, setSubmitError} = useSubmitError(knownErrorMessage);
  const [needsTwoFactorCode, setNeedsTwoFactorCode] = useState(false);
  const {
    control,
    handleSubmit,
    setError,
    formState: {isSubmitting},
  } = useForm<PinSetupModel>({
    resolver: zodResolver(PinSetupSchema),
    mode: 'onTouched',
    defaultValues: {pin: '', confirmPin: '', password: '', twoFactorCode: ''},
  });

  const onSubmit = useCallback(
    async ({pin, password, twoFactorCode}: PinSetupModel) => {
      setSubmitError(null);
      const code = twoFactorCode.trim();
      if (needsTwoFactorCode && !code) {
        setError('twoFactorCode', {
          message: new TwoFactorCodeRequiredError().message,
        });
        return;
      }
      try {
        await repository.configurePin({
          pin,
          password,
          twoFactorCode: needsTwoFactorCode ? code : undefined,
        });
        onConfigured?.();
      } catch (error) {
        if (error instanceof TwoFactorCodeRequiredError) {
          setNeedsTwoFactorCode(true);
          setError('twoFactorCode', {message: error.message});
        } else if (error instanceof PinWrongPasswordError) {
          setError('password', {message: error.message});
        } else if (error instanceof PinInvalidTwoFactorCodeError) {
          setError('twoFactorCode', {message: error.message});
        } else {
          setSubmitError(error);
        }
      }
    },
    [needsTwoFactorCode, onConfigured, repository, setError, setSubmitError],
  );

  return {
    control,
    isSubmitting,
    needsTwoFactorCode,
    submit: handleSubmit(onSubmit),
    submitError,
    setSubmitError,
  };
}
