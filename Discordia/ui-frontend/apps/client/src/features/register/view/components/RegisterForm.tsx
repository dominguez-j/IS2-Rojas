import {StyleSheet, View} from 'react-native';
import {
  EMAIL_MAX_LENGTH,
  MAX_PASSWORD_LENGTH,
  USERNAME_MAX_LENGTH,
} from '@discordia/contracts';
import {RegisterRepository} from '../../model/RegisterRepository';
import {useRegisterForm} from '../../viewmodel/useRegisterForm';
import {
  FormActions,
  FormControllerPasswordInputField,
  FormControllerTextInput,
  spacing,
} from '@discordia/design-system';
import Animated, {FadeInDown} from 'react-native-reanimated';

type RegisterFormProps = {
  repository: RegisterRepository;
  setSubmitError?: (error: unknown) => void;
  onRegistered?: () => void;
};

export function RegisterForm({
  repository,
  setSubmitError,
  onRegistered,
}: RegisterFormProps) {
  const {control, isSubmitting, handleSubmit, onSubmit, passwordStrength} =
    useRegisterForm({repository, onRegistered, setSubmitError});
  return (
    <Animated.View entering={FadeInDown.duration(400)}>
      <FormControllerTextInput
        control={control}
        name="username"
        placeholder="discordia_user"
        testID="text-input-username-register-form"
        label="NOMBRE DE USUARIO"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="off"
        maxLength={USERNAME_MAX_LENGTH}
      />
      <FormControllerTextInput
        control={control}
        name="email"
        placeholder="tuemail@ejemplo.com"
        testID="text-input-email-register-form"
        label="EMAIL"
        hint="Campo obligatorio."
        editable={!isSubmitting}
        autocomplete="email"
        maxLength={EMAIL_MAX_LENGTH}
      />
      <View style={[styles.password]}>
        <FormControllerPasswordInputField
          control={control}
          name="password"
          placeholder=""
          testID="text-input-password-register-form"
          label="CONTRASEÑA"
          hint="Campo obligatorio."
          editable={!isSubmitting}
          autocomplete="password"
          maxLength={MAX_PASSWORD_LENGTH}
          passwordStrengthMeter
          passwordStrength={passwordStrength}
          passwordStrenghMeterLabel="FORTALEZA DE CONTRASEÑA"
        />
        <FormControllerPasswordInputField
          control={control}
          name="confirmPassword"
          placeholder=""
          testID="text-input-repeat-password-register-form"
          label="REPETIR CONTRASEÑA"
          hint="Campo obligatorio."
          editable={!isSubmitting}
          maxLength={MAX_PASSWORD_LENGTH}
        />
      </View>

      <FormActions
        onSubmit={handleSubmit(onSubmit)}
        submitTitle="Registrarse"
        submitTestID="register-form-submit-button"
        isSubmitting={isSubmitting}
        cancelable={false}
      />
    </Animated.View>
  );
}

const styles = StyleSheet.create({
  password: {
    flex: 1,
    flexDirection: 'column',
    gap: spacing.md,
  },
});
