import {
  FormActions,
  FormControllerDropdownSelect,
  FormControllerTextInput,
  colors,
} from '@discordia/design-system';
import Animated, {FadeInDown} from 'react-native-reanimated';
import type {ChannelType} from '@discordia/contracts';

import type {CreateChannelRepository} from '../../model/CreateChannelRepository';
import {useCreateChannelForm} from '../../viewmodel/useCreateChannelForm';

type CreateChannelFormInputType = {
  serverId: string;
  repository: CreateChannelRepository;
  onCreated?: () => void;
  onCancel?: () => void;
  setSubmitError?: (error: string | null) => void;
  categoryId?: string;
  initialType?: ChannelType;
};

export function CreateChannelForm({
  serverId,
  repository,
  onCreated,
  onCancel,
  setSubmitError,
  categoryId,
  initialType = 'TEXT',
}: CreateChannelFormInputType) {
  const {control, isSubmitting, handleSubmit, onSubmit} = useCreateChannelForm({
    serverId,
    repository,
    onCreated,
    setSubmitError,
    categoryId,
    initialType,
  });

  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerTextInput
        control={control}
        name="name"
        placeholder=""
        testID="text-input-name-create-channel-form"
        label="NOMBRE DE CANAL"
        hint="Campo obligatorio. Entre 1 y 30 caracteres."
        editable={!isSubmitting}
        autocomplete="off"
      />

      <FormControllerTextInput
        control={control}
        name="topic"
        placeholder=""
        testID="text-input-topic-create-channel-form"
        label="TEMA (OPCIONAL)"
        hint="Máximo 30 caracteres."
        editable={!isSubmitting}
        autocomplete="off"
        maxLength={30}
      />

      <FormControllerDropdownSelect
        control={control}
        name="type"
        testID="select-type-create-channel-form"
        label="TIPO DE CANAL"
        hint="Seleccioná el tipo de canal."
        placeholder="Seleccioná una opción"
        options={[
          {
            label: 'Canal de texto',
            value: 'TEXT',
            icon: 'channelText',
            iconColor: colors.accent,
          },
          {
            label: 'Canal de voz',
            value: 'VOICE',
            icon: 'channelVoice',
            iconColor: colors.accent,
          },
        ]}
        editable={!isSubmitting}
      />

      <FormActions
        onCancel={onCancel}
        onSubmit={handleSubmit(onSubmit)}
        cancelTitle="Cancelar"
        submitTitle="Crear"
        submitTestID="create-channel-submit-button"
        isSubmitting={isSubmitting}
      />
    </Animated.View>
  );
}
