import {useForm, useWatch} from 'react-hook-form';
import {RegisterRepository} from '../model/RegisterRepository';
import {RegisterForm, RegisterFormSchema} from '../model/RegisterModel';
import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {getPasswordStrength} from '../../../shared/validation/passwordStrength';

type RegisterFormProps = {
  repository: RegisterRepository;
  setSubmitError?: (error: unknown) => void;
  onRegistered?: () => void;
};

export function useRegisterForm({
  repository,
  setSubmitError,
  onRegistered,
}: RegisterFormProps) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<RegisterForm>({
    resolver: zodResolver(RegisterFormSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues: {
      username: '',
      email: '',
      password: '',
      confirmPassword: '',
    },
  });
  const password = useWatch({
    control,
    name: 'password',
  });
  const passwordStrength = getPasswordStrength(password);

  const onSubmit = useCallback(
    async (data: RegisterForm) => {
      setSubmitError?.(null);
      try {
        await repository.register({
          username: data.username.trim(),
          email: data.email.trim(),
          password: data.password,
        });
        onRegistered?.();
      } catch (error: unknown) {
        setSubmitError?.(error);
      }
    },
    [onRegistered, setSubmitError, repository],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
    passwordStrength,
  };
}
