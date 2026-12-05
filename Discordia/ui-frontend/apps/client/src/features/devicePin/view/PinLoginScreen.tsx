import {useEffect} from 'react';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  AuthScreenLayout,
  FormActions,
  useToast,
} from '@discordia/design-system';

import type {PinLoginRepository} from '../model/DevicePinModel';
import {usePinLoginViewModel} from '../viewmodel/usePinLoginViewModel';
import {PinField} from './components/PinField';

export function PinLoginScreen({
  repository,
  onLoggedIn,
  onBlocked,
  onUsePasswordPress,
}: {
  repository: PinLoginRepository;
  onLoggedIn?: () => void;
  /** Tras el bloqueo hay que volver al login con email y contraseña. */
  onBlocked?: () => void;
  onUsePasswordPress?: () => void;
}) {
  const {control, isSubmitting, blocked, submit, submitError, setSubmitError} =
    usePinLoginViewModel({repository, onLoggedIn});
  const {showToast} = useToast();

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'pin-login-submit-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  useEffect(() => {
    if (blocked) {
      onBlocked?.();
    }
  }, [blocked, onBlocked]);

  return (
    <AuthScreenLayout
      title="Ingresar con PIN"
      subtitle="Usá el PIN que configuraste en este dispositivo."
      footerLinkText="Ingresar con email y contraseña"
      onFooterLinkPress={onUsePasswordPress}>
      <Animated.View entering={FadeInDown.duration(400)}>
        <PinField
          control={control}
          name="pin"
          label="PIN"
          testID="text-input-pin-login"
          editable={!isSubmitting && !blocked}
        />
        <FormActions
          onSubmit={submit}
          submitTitle="Ingresar"
          submitTestID="pin-login-submit-button"
          isSubmitting={isSubmitting}
          cancelable={false}
        />
      </Animated.View>
    </AuthScreenLayout>
  );
}
