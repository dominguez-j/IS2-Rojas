import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback, useState} from 'react';
import {useForm, useWatch} from 'react-hook-form';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  InvalidTwoFactorLoginCodeError,
  TwoFactorLoginExpiredError,
  TwoFactorLoginSchema,
  type TwoFactorLoginModel,
  type TwoFactorLoginOutcome,
  type TwoFactorLoginRepository,
} from '../model/TwoFactorModel';

export function useTwoFactorLoginViewModel({
  repository,
  onLoggedIn,
}: {
  repository: TwoFactorLoginRepository;
  onLoggedIn?: (outcome: TwoFactorLoginOutcome) => void;
}) {
  const [expired, setExpired] = useState(false);
  const {submitError, setSubmitError} = useSubmitError(error =>
    error instanceof InvalidTwoFactorLoginCodeError ||
    error instanceof TwoFactorLoginExpiredError
      ? error.message
      : null,
  );
  const {
    control,
    handleSubmit,
    setValue,
    clearErrors,
    formState: {isSubmitting},
  } = useForm<TwoFactorLoginModel>({
    resolver: zodResolver(TwoFactorLoginSchema),
    mode: 'onTouched',
    defaultValues: {useRecoveryCode: false, code: ''},
  });
  const useRecoveryCode = useWatch({control, name: 'useRecoveryCode'});

  const toggleRecoveryCode = useCallback(() => {
    setValue('useRecoveryCode', !useRecoveryCode);
    setValue('code', '');
    clearErrors('code');
  }, [clearErrors, setValue, useRecoveryCode]);

  const onSubmit = useCallback(
    async ({code}: TwoFactorLoginModel) => {
      setSubmitError(null);
      try {
        const outcome = await repository.verify(code);
        onLoggedIn?.(outcome);
      } catch (error) {
        if (error instanceof TwoFactorLoginExpiredError) {
          setExpired(true);
        }
        setValue('code', '');
        setSubmitError(error);
      }
    },
    [onLoggedIn, repository, setSubmitError, setValue],
  );

  const cancel = useCallback(() => repository.cancel(), [repository]);

  return {
    control,
    isSubmitting,
    useRecoveryCode,
    toggleRecoveryCode,
    expired,
    submit: handleSubmit(onSubmit),
    submitError,
    setSubmitError,
    cancel,
  };
}
