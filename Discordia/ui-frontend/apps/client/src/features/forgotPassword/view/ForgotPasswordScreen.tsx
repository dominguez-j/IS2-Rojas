import {useCallback, useEffect} from 'react';

import {AuthScreenLayout, useToast} from '@discordia/design-system';

import {ForgotPasswordRepository} from '../model/ForgotPasswordRepository';
import {useForgotPasswordViewModel} from '../viewmodel/useForgotPasswordViewModel';
import {ForgotPasswordForm} from './components/ForgotPasswordForm';

export function ForgotPasswordScreen({
  repository,
  onSuccess,
  onLoginPress,
}: {
  repository: ForgotPasswordRepository;
  onSuccess?: () => void;
  onLoginPress?: () => void;
}) {
  const {submitError, setSubmitError} = useForgotPasswordViewModel();
  const {showToast} = useToast();

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'forgot-password-submit-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  const handleSuccess = useCallback(() => {
    showToast({
      tone: 'success',
      message:
        'Si el correo está registrado, te enviaremos un enlace para restablecer tu contraseña.',
      testID: 'forgot-password-success-toast',
    });
    onSuccess?.();
  }, [onSuccess, showToast]);

  return (
    <>
      <AuthScreenLayout
        title="Recuperar contraseña"
        subtitle="Ingresá tu correo electrónico y te enviaremos un enlace para restablecer tu contraseña."
        footerLinkText="Volver al inicio de sesión"
        onFooterLinkPress={onLoginPress}>
        <ForgotPasswordForm
          repository={repository}
          onSuccess={handleSuccess}
          setSubmitError={setSubmitError}
        />
      </AuthScreenLayout>
    </>
  );
}
