import {
  FormActions,
  FormControllerPasswordInputField,
} from '@discordia/design-system';
import {MAX_PASSWORD_LENGTH} from '@discordia/contracts';
import Animated, {FadeInDown} from 'react-native-reanimated';
import type {RecoverPasswordRepository} from '../../model/RecoverPasswordRepository';
import {useRecoverPasswordForm} from '../../viewmodel/useRecoverPasswordForm';

type RecoverPasswordFormProps = {
  repository: RecoverPasswordRepository;
  token: string;
  setSubmitError?: (error: unknown) => void;
  onSuccess?: () => void;
};

export function RecoverPasswordForm({
  repository,
  token,
  setSubmitError,
  onSuccess,
}: RecoverPasswordFormProps) {
  const {control, isSubmitting, handleSubmit, onSubmit} =
    useRecoverPasswordForm({repository, token, setSubmitError, onSuccess});

  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerPasswordInputField
        control={control}
        name="newPassword"
        placeholder=""
        testID="text-input-new-password-recover-password-form"
        label="NUEVA CONTRASEÑA"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="new-password"
        maxLength={MAX_PASSWORD_LENGTH}
      />

      <FormControllerPasswordInputField
        control={control}
        name="confirmNewPassword"
        placeholder=""
        testID="text-input-confirm-password-recover-password-form"
        label="CONFIRMAR NUEVA CONTRASEÑA"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="new-password"
        maxLength={MAX_PASSWORD_LENGTH}
      />

      <FormActions
        onSubmit={handleSubmit(onSubmit)}
        submitTitle="Cambiar contraseña"
        submitTestID="recover-password-form-submit-button"
        isSubmitting={isSubmitting}
        cancelable={false}
      />
    </Animated.View>
  );
}
