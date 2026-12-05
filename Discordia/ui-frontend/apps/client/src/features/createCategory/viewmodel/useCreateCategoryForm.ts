import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';

import {
  CreateCategoryForm,
  CreateCategoryFormSchema,
} from '../model/CreateCategoryForm';
import type {CreateCategoryRepository} from '../model/CreateCategoryRepository';

type CreateCategoryFormInputType = {
  serverId: string;
  repository: CreateCategoryRepository;
  onCreated?: () => void;
  setSubmitError?: (error: string | null) => void;
};

export function useCreateCategoryForm({
  serverId,
  repository,
  onCreated,
  setSubmitError,
}: CreateCategoryFormInputType) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<CreateCategoryForm>({
    resolver: zodResolver(CreateCategoryFormSchema),
    defaultValues: {
      name: '',
    },
  });

  const onSubmit = useCallback(
    async (data: CreateCategoryForm) => {
      setSubmitError?.(null);
      try {
        await repository.createCategory(serverId, data.name.trim());
        onCreated?.();
      } catch {
        setSubmitError?.('No se pudo crear la categoría. Intentá nuevamente.');
      }
    },
    [serverId, onCreated, setSubmitError, repository],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
  };
}
