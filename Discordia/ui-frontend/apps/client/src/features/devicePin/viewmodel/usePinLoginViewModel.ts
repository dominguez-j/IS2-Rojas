import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback, useState} from 'react';
import {useForm} from 'react-hook-form';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  InvalidPinError,
  PinBlockedError,
  PinLoginSchema,
  type PinLoginModel,
  type PinLoginRepository,
} from '../model/DevicePinModel';

export function usePinLoginViewModel({
  repository,
  onLoggedIn,
}: {
  repository: PinLoginRepository;
  onLoggedIn?: () => void;
}) {
  const [blocked, setBlocked] = useState(false);
  const {submitError, setSubmitError} = useSubmitError(error =>
    error instanceof InvalidPinError || error instanceof PinBlockedError
      ? error.message
      : null,
  );
  const {
    control,
    handleSubmit,
    reset,
    formState: {isSubmitting},
  } = useForm<PinLoginModel>({
    resolver: zodResolver(PinLoginSchema),
    mode: 'onTouched',
    defaultValues: {pin: ''},
  });

  const onSubmit = useCallback(
    async ({pin}: PinLoginModel) => {
      setSubmitError(null);
      try {
        await repository.loginWithPin(pin);
        onLoggedIn?.();
      } catch (error) {
        if (error instanceof PinBlockedError) {
          setBlocked(true);
        }
        reset({pin: ''});
        setSubmitError(error);
      }
    },
    [onLoggedIn, repository, reset, setSubmitError],
  );

  return {
    control,
    isSubmitting,
    blocked,
    submit: handleSubmit(onSubmit),
    submitError,
    setSubmitError,
  };
}
