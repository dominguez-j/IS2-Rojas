import {ForgotPasswordRepository} from '../../model/ForgotPasswordRepository';
import {useForgotPasswordForm} from '../../viewmodel/useForgotPasswordForm';
import {EMAIL_MAX_LENGTH} from '@discordia/contracts';
import {FormActions, FormControllerTextInput} from '@discordia/design-system';
import Animated, {FadeInDown} from 'react-native-reanimated';

type ForgotPasswordFormProps = {
  repository: ForgotPasswordRepository;
  setSubmitError?: (error: unknown) => void;
  onSuccess?: () => void;
};

export function ForgotPasswordForm({
  repository,
  setSubmitError,
  onSuccess,
}: ForgotPasswordFormProps) {
  const {control, isSubmitting, handleSubmit, onSubmit} = useForgotPasswordForm(
    {repository, setSubmitError, onSuccess},
  );

  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerTextInput
        control={control}
        name="email"
        placeholder="tuemail@ejemplo.com"
        testID="text-input-email-forgot-password-form"
        label="EMAIL"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="email"
        maxLength={EMAIL_MAX_LENGTH}
      />

      <FormActions
        onSubmit={handleSubmit(onSubmit)}
        submitTitle="Enviar enlace"
        submitTestID="forgot-password-form-submit-button"
        isSubmitting={isSubmitting}
        cancelable={false}
      />
    </Animated.View>
  );
}
