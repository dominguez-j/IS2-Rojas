import {FormActions, FormControllerTextInput} from '@discordia/design-system';
import Animated, {FadeInDown} from 'react-native-reanimated';

import type {CreateCategoryRepository} from '../../model/CreateCategoryRepository';
import {useCreateCategoryForm} from '../../viewmodel/useCreateCategoryForm';

type CreateCategoryFormInputType = {
  serverId: string;
  repository: CreateCategoryRepository;
  onCreated?: () => void;
  onCancel?: () => void;
  setSubmitError?: (error: string | null) => void;
};

export function CreateCategoryForm({
  serverId,
  repository,
  onCreated,
  onCancel,
  setSubmitError,
}: CreateCategoryFormInputType) {
  const {control, isSubmitting, handleSubmit, onSubmit} = useCreateCategoryForm(
    {
      serverId,
      repository,
      onCreated,
      setSubmitError,
    },
  );

  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerTextInput
        control={control}
        name="name"
        placeholder=""
        testID="text-input-name-create-category-form"
        label="NOMBRE DE CATEGORÍA"
        hint="Campo obligatorio. Entre 1 y 30 caracteres."
        editable={!isSubmitting}
        autocomplete="off"
      />

      <FormActions
        onCancel={onCancel}
        onSubmit={handleSubmit(onSubmit)}
        cancelTitle="Cancelar"
        submitTitle="Crear"
        submitTestID="create-category-submit-button"
        isSubmitting={isSubmitting}
      />
    </Animated.View>
  );
}
