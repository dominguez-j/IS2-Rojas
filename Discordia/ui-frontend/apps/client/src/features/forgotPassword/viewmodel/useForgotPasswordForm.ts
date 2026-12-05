import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';
import {
  ForgotPasswordModel,
  ForgotPasswordSchema,
} from '../model/ForgotPasswordModel';
import type {ForgotPasswordRepository} from '../model/ForgotPasswordRepository';

type ForgotPasswordFormProps = {
  repository: ForgotPasswordRepository;
  setSubmitError?: (error: unknown) => void;
  onSuccess?: () => void;
};

export function useForgotPasswordForm({
  repository,
  setSubmitError,
  onSuccess,
}: ForgotPasswordFormProps) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<ForgotPasswordModel>({
    resolver: zodResolver(ForgotPasswordSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues: {
      email: '',
    },
  });

  const onSubmit = useCallback(
    async (data: ForgotPasswordModel) => {
      setSubmitError?.(null);
      try {
        await repository.forgotPassword({email: data.email.trim()});
        onSuccess?.();
      } catch (error: unknown) {
        setSubmitError?.(error);
      }
    },
    [onSuccess, setSubmitError, repository],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
  };
}
