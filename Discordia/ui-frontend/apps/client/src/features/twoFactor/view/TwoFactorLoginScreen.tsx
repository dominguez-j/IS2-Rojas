import {useCallback, useEffect} from 'react';
import {StyleSheet, TouchableOpacity, View} from 'react-native';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {TOTP_CODE_LENGTH} from '@discordia/contracts';
import {
  AuthScreenLayout,
  FormActions,
  FormControllerTextInput,
  spacing,
  Text,
  useToast,
} from '@discordia/design-system';

import type {
  TwoFactorLoginOutcome,
  TwoFactorLoginRepository,
} from '../model/TwoFactorModel';
import {useTwoFactorLoginViewModel} from '../viewmodel/useTwoFactorLoginViewModel';

// "xxxx-xxxx": el guion es opcional al tipear.
const RECOVERY_CODE_MAX_LENGTH = 9;

export function TwoFactorLoginScreen({
  repository,
  onLoggedIn,
  onBackToLogin,
}: {
  repository: TwoFactorLoginRepository;
  onLoggedIn?: () => void;
  /** Al cancelar o cuando el desafío ya no sirve, se vuelve a pedir la contraseña. */
  onBackToLogin?: () => void;
}) {
  const {showToast} = useToast();
  const handleLoggedIn = useCallback(
    ({recoveryCodeUsed, remainingRecoveryCodes}: TwoFactorLoginOutcome) => {
      if (recoveryCodeUsed) {
        showToast({
          tone: 'success',
          message: `Ingresaste con un código de recuperación (te quedan ${remainingRecoveryCodes}). Te recomendamos generar una lista nueva desde tu perfil, en "Verificación en dos pasos".`,
          testID: 'two-factor-recovery-used-toast',
        });
      }
      onLoggedIn?.();
    },
    [onLoggedIn, showToast],
  );
  const {
    control,
    isSubmitting,
    useRecoveryCode,
    toggleRecoveryCode,
    expired,
    submit,
    submitError,
    setSubmitError,
    cancel,
  } = useTwoFactorLoginViewModel({repository, onLoggedIn: handleLoggedIn});

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'two-factor-login-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  useEffect(() => {
    if (expired) {
      onBackToLogin?.();
    }
  }, [expired, onBackToLogin]);

  const backToLogin = () => {
    cancel();
    onBackToLogin?.();
  };

  return (
    <AuthScreenLayout
      title="Verificación en dos pasos"
      subtitle={
        useRecoveryCode
          ? 'Ingresá uno de tus códigos de recuperación. Cada uno sirve una sola vez.'
          : 'Ingresá el código de 6 dígitos que muestra tu app autenticadora.'
      }
      footerLinkText="Volver al inicio de sesión"
      onFooterLinkPress={backToLogin}>
      <Animated.View entering={FadeInDown.duration(400)}>
        <FormControllerTextInput
          // Cambiar de modo cambia el teclado: se remonta el input para que lo tome.
          key={useRecoveryCode ? 'recovery' : 'totp'}
          control={control}
          name="code"
          label={useRecoveryCode ? 'CÓDIGO DE RECUPERACIÓN' : 'CÓDIGO'}
          testID="text-input-two-factor-code"
          placeholder={useRecoveryCode ? 'xxxx-xxxx' : '123456'}
          hint={
            useRecoveryCode
              ? 'Formato xxxx-xxxx.'
              : 'El código cambia cada 30 segundos.'
          }
          editable={!isSubmitting && !expired}
          autocomplete={useRecoveryCode ? 'off' : 'one-time-code'}
          keyboardType={useRecoveryCode ? 'default' : 'number-pad'}
          maxLength={
            useRecoveryCode ? RECOVERY_CODE_MAX_LENGTH : TOTP_CODE_LENGTH
          }
          onSubmitEditing={() => void submit()}
        />
        <FormActions
          onSubmit={submit}
          submitTitle="Verificar"
          submitTestID="two-factor-login-submit"
          isSubmitting={isSubmitting}
          cancelable={false}
        />
        <View style={styles.toggleRow}>
          <TouchableOpacity
            accessibilityRole="button"
            onPress={toggleRecoveryCode}
            disabled={isSubmitting}
            testID="two-factor-toggle-recovery">
            <Text variant="link">
              {useRecoveryCode
                ? 'Usar el código de la app'
                : '¿No tenés acceso a la app? Usá un código de recuperación'}
            </Text>
          </TouchableOpacity>
        </View>
      </Animated.View>
    </AuthScreenLayout>
  );
}

const styles = StyleSheet.create({
  toggleRow: {
    alignItems: 'center',
    marginTop: spacing.md,
  },
});
