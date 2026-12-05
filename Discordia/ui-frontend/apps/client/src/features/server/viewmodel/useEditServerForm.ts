import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';

import {EditServerForm, EditServerFormSchema} from '../model/EditServerForm';
import type {EditServerInput} from '../model/EditServerForm';

type EditServerFormInput = {
  defaultValues: EditServerForm;
  onSave: (data: EditServerInput) => Promise<boolean>;
  onSaved?: () => void;
};

export function useEditServerForm({
  defaultValues,
  onSave,
  onSaved,
}: EditServerFormInput) {
  const {
    control,
    handleSubmit,
    reset,
    formState: {errors, isSubmitting},
  } = useForm<EditServerForm>({
    resolver: zodResolver(EditServerFormSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues,
  });

  const onSubmit = useCallback(
    async (data: EditServerForm) => {
      const saved = await onSave({
        name: data.name.trim(),
        description: data.description?.trim() ?? '',
      });
      if (saved) {
        onSaved?.();
      }
    },
    [onSave, onSaved],
  );

  return {
    control,
    handleSubmit,
    reset,
    errors,
    isSubmitting,
    onSubmit,
  };
}
