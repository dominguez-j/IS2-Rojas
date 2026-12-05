import {zodResolver} from '@hookform/resolvers/zod';
import {useCallback} from 'react';
import {useForm} from 'react-hook-form';
import type {ChannelType} from '@discordia/contracts';

import {
  CreateChannelForm,
  CreateChannelFormSchema,
} from '../model/CreateChannelForm';
import type {CreateChannelRepository} from '../model/CreateChannelRepository';

type CreateChannelFormInputType = {
  serverId: string;
  repository: CreateChannelRepository;
  onCreated?: () => void;
  setSubmitError?: (error: string | null) => void;
  categoryId?: string;
  initialType?: ChannelType;
};

export function useCreateChannelForm({
  serverId,
  repository,
  onCreated,
  setSubmitError,
  categoryId,
  initialType = 'TEXT',
}: CreateChannelFormInputType) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<CreateChannelForm>({
    resolver: zodResolver(CreateChannelFormSchema),
    defaultValues: {
      name: '',
      type: initialType,
      categoryId,
      topic: '',
    },
  });

  const onSubmit = useCallback(
    async (data: CreateChannelForm) => {
      setSubmitError?.(null);
      try {
        const topic = data.topic?.trim();
        await repository.createChannel(
          serverId,
          data.name.trim(),
          data.type,
          data.categoryId,
          topic || undefined,
        );
        onCreated?.();
      } catch {
        setSubmitError?.('No se pudo crear el canal. Intentá nuevamente.');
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
