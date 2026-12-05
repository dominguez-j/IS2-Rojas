import {useCallback, useEffect} from 'react';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  AuthScreenLayout,
  FormActions,
  FormControllerPasswordInputField,
  FormControllerTextInput,
  useToast,
} from '@discordia/design-system';

import type {PinSetupRepository} from '../model/DevicePinModel';
import {usePinSetupViewModel} from '../viewmodel/usePinSetupViewModel';
import {PinField} from './components/PinField';

export function PinSetupScreen({
  repository,
  onConfigured,
  onCancel,
}: {
  repository: PinSetupRepository;
  onConfigured?: () => void;
  onCancel?: () => void;
}) {
  const {showToast} = useToast();
  const handleConfigured = useCallback(() => {
    showToast({
      tone: 'success',
      message: 'Listo: ya podés ingresar con tu PIN en este dispositivo.',
      testID: 'pin-setup-success-toast',
    });
    onConfigured?.();
  }, [onConfigured, showToast]);
  const {
    control,
    isSubmitting,
    needsTwoFactorCode,
    submit,
    submitError,
    setSubmitError,
  } = usePinSetupViewModel({
    repository,
    onConfigured: handleConfigured,
  });

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'pin-setup-submit-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  return (
    <AuthScreenLayout
      title="Configurar PIN"
      subtitle="Elegí un PIN para ingresar rápido desde este dispositivo, sin tu email ni contraseña."
      footerLinkText="Cancelar"
      onFooterLinkPress={onCancel}>
      <Animated.View entering={FadeInDown.duration(400)}>
        <PinField
          control={control}
          name="pin"
          label="PIN"
          testID="text-input-pin-setup"
          editable={!isSubmitting}
        />
        <PinField
          control={control}
          name="confirmPin"
          label="REPETÍ EL PIN"
          testID="text-input-pin-setup-confirm"
          editable={!isSubmitting}
        />
        <FormControllerPasswordInputField
          control={control}
          name="password"
          label="CONTRASEÑA"
          testID="text-input-pin-setup-password"
          placeholder=""
          hint="Tu contraseña actual, para confirmar que sos vos."
          editable={!isSubmitting}
          autocomplete="password"
        />
        {needsTwoFactorCode ? (
          <FormControllerTextInput
            control={control}
            name="twoFactorCode"
            label="CÓDIGO DE VERIFICACIÓN"
            testID="text-input-pin-setup-two-factor"
            placeholder="123456"
            hint="El código de tu app de autenticación o uno de recuperación."
            editable={!isSubmitting}
            autocomplete="one-time-code"
          />
        ) : null}
        <FormActions
          onSubmit={submit}
          submitTitle="Guardar PIN"
          submitTestID="pin-setup-submit-button"
          isSubmitting={isSubmitting}
          cancelable={false}
        />
      </Animated.View>
    </AuthScreenLayout>
  );
}
