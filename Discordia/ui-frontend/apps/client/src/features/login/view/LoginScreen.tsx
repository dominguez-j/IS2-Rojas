import {useCallback, useEffect, useRef} from 'react';
import {StyleSheet, TouchableOpacity, View} from 'react-native';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  AuthScreenLayout,
  Text,
  spacing,
  useToast,
} from '@discordia/design-system';
import {ServerUnavailableScreen} from '../../../shared/components/ServerUnavailableScreen';

import {LoginRepository} from '../model/LoginRepository';
import {
  GoogleLoginSection,
  type GoogleLoginDependencies,
} from './GoogleLoginSection';
import {useLoginViewModel} from '../viewmodel/useLoginViewModel';
import {LoginForm} from './components/LoginForm';

export function LoginScreen({
  repository,
  onLoggedIn,
  onTwoFactorRequired,
  onRegisterPress,
  google,
  onForgotPasswordPress,
  onPinLoginPress,
  accountLabel,
  onCancel,
  registrationSuccess = false,
  passwordResetRequested = false,
  onRegistrationSuccessDismiss,
  onPasswordResetRequestedDismiss,
  brandAccessibilityLabel,
  onBrandPress,
}: {
  repository: LoginRepository;
  google?: GoogleLoginDependencies;
  accountLabel?: string;
  onCancel?: () => void;
  onLoggedIn?: () => void;
  /** La contraseña fue correcta pero la cuenta pide el código de 2FA. */
  onTwoFactorRequired?: () => void;
  onRegisterPress?: () => void;
  onForgotPasswordPress?: () => void;
  /** Solo llega cuando este dispositivo tiene PIN configurado. */
  onPinLoginPress?: () => void;
  registrationSuccess?: boolean;
  passwordResetRequested?: boolean;
  onRegistrationSuccessDismiss?: () => void;
  onPasswordResetRequestedDismiss?: () => void;
  brandAccessibilityLabel?: string;
  onBrandPress?: () => void;
}) {
  const {submitError, setSubmitError, gatewayUnavailable, retryGateway} =
    useLoginViewModel();
  const {showToast, hideToast} = useToast();

  useEffect(() => {
    if (registrationSuccess) {
      showToast({
        tone: 'success',
        message: '¡Tu cuenta se creó correctamente! Ya podés iniciar sesión.',
        testID: 'registration-success-toast',
        onDismiss: onRegistrationSuccessDismiss,
      });
    } else if (passwordResetRequested) {
      showToast({
        tone: 'success',
        message:
          'Si el correo está registrado, te enviaremos un enlace para restablecer tu contraseña.',
        testID: 'password-reset-requested-toast',
        onDismiss: onPasswordResetRequestedDismiss,
      });
    }
  }, [
    onPasswordResetRequestedDismiss,
    onRegistrationSuccessDismiss,
    passwordResetRequested,
    registrationSuccess,
    showToast,
  ]);

  const handleErrorDismiss = useCallback(() => {
    setSubmitError(null);
  }, [setSubmitError]);

  // Rastrea si el toast visible es el de error para no ocultar los de éxito
  // cuando submitError se limpia tras un login exitoso.
  const errorToastVisibleRef = useRef(false);

  useEffect(() => {
    if (submitError) {
      errorToastVisibleRef.current = true;
      showToast({
        message: submitError,
        testID: 'login-submit-error',
        onDismiss: handleErrorDismiss,
      });
    } else if (errorToastVisibleRef.current) {
      errorToastVisibleRef.current = false;
      hideToast();
    }
  }, [handleErrorDismiss, hideToast, showToast, submitError]);

  if (gatewayUnavailable) {
    return (
      <ServerUnavailableScreen
        onRetry={async () => retryGateway()}
        onBack={onCancel ?? onBrandPress}
      />
    );
  }

  return (
    <>
      <AuthScreenLayout
        brandAccessibilityLabel={brandAccessibilityLabel}
        onBrandPress={onBrandPress}
        title={onCancel && !accountLabel ? 'Agregar cuenta' : 'Iniciar sesión'}
        subtitle={
          accountLabel
            ? `Volvé a iniciar sesión como ${accountLabel}.`
            : 'Entrá a tu cuenta para continuar.'
        }
        footerText={onCancel ? undefined : '¿No tenés cuenta? '}
        footerLinkText={onCancel ? 'Volver al selector' : 'Crear cuenta'}
        onFooterLinkPress={onCancel ?? onRegisterPress}
        extraFooter={
          onForgotPasswordPress || onPinLoginPress ? (
            <>
              {onForgotPasswordPress ? (
                <View style={styles.forgotPasswordRow}>
                  <TouchableOpacity
                    accessibilityRole="button"
                    accessibilityLabel="Olvidaste tu contraseña"
                    onPress={onForgotPasswordPress}>
                    <Text variant="link">¿Olvidaste tu contraseña?</Text>
                  </TouchableOpacity>
                </View>
              ) : null}
              {onPinLoginPress ? (
                <View style={styles.forgotPasswordRow}>
                  <TouchableOpacity
                    accessibilityRole="button"
                    accessibilityLabel="Ingresar con PIN"
                    onPress={onPinLoginPress}>
                    <Text variant="link">Ingresar con PIN</Text>
                  </TouchableOpacity>
                </View>
              ) : null}
            </>
          ) : undefined
        }>
        <LoginForm
          repository={repository}
          onLoginSuccess={onLoggedIn}
          onTwoFactorRequired={onTwoFactorRequired}
          setSubmitError={setSubmitError}
        />

        {google ? (
          <Animated.View
            entering={FadeInDown.duration(400)}
            style={styles.googleRow}>
            <GoogleLoginSection
              provider={google.provider}
              repository={google.repository}
              onLoggedIn={onLoggedIn}
            />
          </Animated.View>
        ) : null}
      </AuthScreenLayout>
    </>
  );
}

const styles = StyleSheet.create({
  forgotPasswordRow: {
    flexDirection: 'row',
    justifyContent: 'center',
    alignItems: 'center',
    marginTop: spacing.md,
  },
  googleRow: {
    marginTop: spacing.md,
  },
});
