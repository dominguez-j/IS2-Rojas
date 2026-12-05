import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';
import {
  RecoverPasswordModel,
  RecoverPasswordSchema,
} from '../model/RecoverPasswordModel';
import type {RecoverPasswordRepository} from '../model/RecoverPasswordRepository';

type RecoverPasswordFormProps = {
  repository: RecoverPasswordRepository;
  token: string;
  setSubmitError?: (error: unknown) => void;
  onSuccess?: () => void;
};

export function useRecoverPasswordForm({
  repository,
  token,
  setSubmitError,
  onSuccess,
}: RecoverPasswordFormProps) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<RecoverPasswordModel>({
    resolver: zodResolver(RecoverPasswordSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues: {
      token,
      newPassword: '',
      confirmNewPassword: '',
    },
  });

  const onSubmit = useCallback(
    async (data: RecoverPasswordModel) => {
      setSubmitError?.(null);
      try {
        await repository.recoverPassword({
          token: data.token.trim(),
          newPassword: data.newPassword,
        });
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
