import {useEffect} from 'react';

import {AuthScreenLayout, useToast} from '@discordia/design-system';

import {RecoverPasswordRepository} from '../model/RecoverPasswordRepository';
import {useRecoverPasswordViewModel} from '../viewmodel/useRecoverPasswordViewModel';
import {RecoverPasswordForm} from './components/RecoverPasswordForm';

export function RecoverPasswordScreen({
  repository,
  token,
  onSuccess,
  onLoginPress,
}: {
  repository: RecoverPasswordRepository;
  token: string;
  onSuccess?: () => void;
  onLoginPress?: () => void;
}) {
  const {submitError, setSubmitError, success, setSuccess} =
    useRecoverPasswordViewModel();
  const {showToast} = useToast();

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'recover-password-submit-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  useEffect(() => {
    if (success) {
      showToast({
        tone: 'success',
        message: 'Tu contraseña fue actualizada correctamente.',
        testID: 'recover-password-success-toast',
      });
    }
  }, [showToast, success]);

  return (
    <AuthScreenLayout
      title={success ? 'Contraseña cambiada' : 'Recuperar contraseña'}
      subtitle="Tu contraseña fue actualizada correctamente."
      footerLinkText="Volver al inicio de sesión"
      onFooterLinkPress={onLoginPress}>
      {success ? null : (
        <RecoverPasswordForm
          repository={repository}
          token={token}
          onSuccess={() => {
            setSuccess(true);
            onSuccess?.();
          }}
          setSubmitError={setSubmitError}
        />
      )}
    </AuthScreenLayout>
  );
}
