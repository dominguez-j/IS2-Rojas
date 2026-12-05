import {useCallback, useEffect} from 'react';

import {AuthScreenLayout, useToast} from '@discordia/design-system';

import type {RegisterRepository} from '../model/RegisterRepository';
import {useRegisterViewModel} from '../viewmodel/useRegisterViewModel';
import {RegisterForm} from './components/RegisterForm';

export function RegisterScreen({
  repository,
  onRegistered,
  onLoginPress,
  onBrandPress,
}: {
  repository: RegisterRepository;
  onRegistered?: () => void;
  onLoginPress?: () => void;
  onBrandPress?: () => void;
}) {
  const {submitError, setSubmitError} = useRegisterViewModel();
  const {showToast} = useToast();

  const handleErrorDismiss = useCallback(
    () => setSubmitError(null),
    [setSubmitError],
  );

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'register-submit-error',
        onDismiss: handleErrorDismiss,
      });
    }
  }, [handleErrorDismiss, showToast, submitError]);

  const handleRegistered = useCallback(() => {
    showToast({
      tone: 'success',
      message: '¡Cuenta creada correctamente! Ya podés iniciar sesión.',
      testID: 'register-success-toast',
    });
    onRegistered?.();
  }, [onRegistered, showToast]);

  return (
    <>
      <AuthScreenLayout
        onBrandPress={onBrandPress}
        title="Crear una cuenta"
        subtitle="Completá tus datos para comenzar."
        footerText="¿Ya tenés una cuenta? "
        footerLinkText="Iniciar sesión"
        onFooterLinkPress={onLoginPress}>
        <RegisterForm
          repository={repository}
          setSubmitError={setSubmitError}
          onRegistered={handleRegistered}
        />
      </AuthScreenLayout>
    </>
  );
}
