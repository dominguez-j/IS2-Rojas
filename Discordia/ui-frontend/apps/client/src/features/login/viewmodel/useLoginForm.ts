import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';
import {LoginModel, LoginSchema} from '../model/LoginModel';
import {LoginRepository} from '../model/LoginRepository';

type LoginFormProps = {
  repository: LoginRepository;
  setSubmitError?: (error: unknown) => void;
  onLoginSuccess?: () => void;
  /** La cuenta tiene 2FA: hay que pedir el código antes de dar la sesión. */
  onTwoFactorRequired?: () => void;
};

export function useLoginForm({
  repository,
  setSubmitError,
  onLoginSuccess,
  onTwoFactorRequired,
}: LoginFormProps) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<LoginModel>({
    resolver: zodResolver(LoginSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues: {
      identifier: '',
      password: '',
    },
  });

  const onSubmit = useCallback(
    async (data: LoginModel) => {
      setSubmitError?.(null);
      try {
        const outcome = await repository.login({
          identifier: data.identifier.trim(),
          password: data.password,
        });
        if (outcome === 'two-factor-required') {
          onTwoFactorRequired?.();
        } else {
          onLoginSuccess?.();
        }
      } catch (error: unknown) {
        setSubmitError?.(error);
      }
    },
    [onLoginSuccess, onTwoFactorRequired, setSubmitError, repository],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
  };
}
