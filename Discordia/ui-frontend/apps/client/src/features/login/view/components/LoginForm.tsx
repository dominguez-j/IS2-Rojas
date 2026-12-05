import {LoginRepository} from '../../model/LoginRepository';
import {useLoginForm} from '../../viewmodel/useLoginForm';
import {
  EMAIL_MAX_LENGTH,
  MAX_PASSWORD_LENGTH,
  USERNAME_MAX_LENGTH,
} from '@discordia/contracts';
import {FormActions, FormControllerTextInput} from '@discordia/design-system';
import Animated, {FadeInDown} from 'react-native-reanimated';

type LoginFormProps = {
  repository: LoginRepository;
  setSubmitError?: (error: unknown) => void;
  onLoginSuccess?: () => void;
  onTwoFactorRequired?: () => void;
};

export function LoginForm({
  repository,
  setSubmitError,
  onLoginSuccess,
  onTwoFactorRequired,
}: LoginFormProps) {
  const {control, isSubmitting, handleSubmit, onSubmit} = useLoginForm({
    repository,
    onLoginSuccess,
    onTwoFactorRequired,
    setSubmitError,
  });
  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerTextInput
        control={control}
        name="identifier"
        placeholder="Email o nombre de usuario"
        testID="text-input-identifier-login-form"
        label="EMAIL O USUARIO"
        hint="Ingresá tu email o username."
        editable={!isSubmitting}
        autocomplete="username"
        maxLength={Math.max(EMAIL_MAX_LENGTH, USERNAME_MAX_LENGTH)}
      />
      <FormControllerTextInput
        control={control}
        name="password"
        placeholder=""
        testID="text-input-password-login-form"
        label="CONTRASEÑA"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="password"
        maxLength={MAX_PASSWORD_LENGTH}
        secureTextEntry
        onSubmitEditing={handleSubmit(onSubmit)}
      />

      <FormActions
        onSubmit={handleSubmit(onSubmit)}
        submitTitle="Iniciar sesión"
        submitTestID="login-form-submit-button"
        isSubmitting={isSubmitting}
        cancelable={false}
      />
    </Animated.View>
  );
}
