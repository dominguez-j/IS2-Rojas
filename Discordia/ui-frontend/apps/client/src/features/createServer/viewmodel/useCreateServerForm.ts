import {zodResolver} from '@hookform/resolvers/zod';
import {useForm} from 'react-hook-form';
import {useCallback, useState} from 'react';

import type {PickedAvatarImage} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

import {
  CreateServerForm,
  CreateServerFormSchema,
} from '../model/CreateServerForm';
import {CreateServerRepository} from '../model/CreateServerRepository';
import type {ServerIconImage} from '../../serverIcons/model/ServerIconModel';

/** Ícono elegido en el formulario, con el recorte confirmado en el editor. */
export type CreateServerIconDraft = {
  image: PickedAvatarImage;
  crop: AvatarCrop;
};

type CreateServerFormInputType = {
  repository: CreateServerRepository;
  /** Inicia la carga antes de volver a la lista, con el ID ya confirmado. */
  uploadIcon?: (
    serverId: string,
    image: ServerIconImage,
    previewUri: string,
  ) => Promise<void>;

  onCreated?: () => void;
  setSubmitError?: (error: string | null) => void;
};

export function useCreateServerForm({
  repository,
  uploadIcon,
  onCreated,
  setSubmitError,
}: CreateServerFormInputType) {
  const {
    control,
    handleSubmit,
    formState: {errors, isSubmitting},
  } = useForm<CreateServerForm>({
    resolver: zodResolver(CreateServerFormSchema),
    mode: 'onTouched',
    reValidateMode: 'onChange',
    defaultValues: {
      name: '',
      description: '',
    },
  });
  // Sin ícono elegido el servidor se crea sin imagen y muestra sus iniciales.
  const [icon, setIcon] = useState<CreateServerIconDraft | null>(null);

  const onSubmit = useCallback(
    async (data: CreateServerForm) => {
      setSubmitError?.(null);
      let serverId: string;
      try {
        const description = data.description?.trim();
        serverId = await repository.createServer(
          data.name.trim(),
          description || undefined,
        );
      } catch {
        setSubmitError?.('No se pudo crear el servidor. Intentá nuevamente.');
        return;
      }
      if (icon && uploadIcon) {
        void uploadIcon(
          serverId,
          {
            mimeType: icon.image.mimeType,
            blob: icon.image.blob,
            crop: icon.crop,
          },
          icon.image.uri,
        ).catch(() => undefined);
      }
      onCreated?.();
    },
    [icon, onCreated, setSubmitError, repository, uploadIcon],
  );

  return {
    control,
    handleSubmit,
    errors,
    isSubmitting,
    onSubmit,
    icon,
    setIcon,
  };
}
