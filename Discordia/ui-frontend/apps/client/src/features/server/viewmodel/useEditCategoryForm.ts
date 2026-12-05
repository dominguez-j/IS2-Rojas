import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';

import {
  EditCategoryForm,
  EditCategoryFormSchema,
} from '../model/EditCategoryForm';
import type {UpdateCategoryInput} from '../model/ServerRepository';

type EditCategoryFormInput = {
  defaultValues: EditCategoryForm;
  onSave: (data: UpdateCategoryInput) => Promise<void>;
  onSaved?: () => void;
};

export function useEditCategoryForm({
  defaultValues,
  onSave,
  onSaved,
}: EditCategoryFormInput) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<EditCategoryForm>({
    resolver: zodResolver(EditCategoryFormSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues,
  });

  const onSubmit = useCallback(
    async (data: EditCategoryForm) => {
      await onSave({name: data.name.trim()});
      onSaved?.();
    },
    [onSave, onSaved],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
  };
}
