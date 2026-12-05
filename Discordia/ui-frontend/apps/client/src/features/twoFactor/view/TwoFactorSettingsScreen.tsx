import {useCallback, useEffect} from 'react';
import {ActivityIndicator, StyleSheet, View} from 'react-native';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {MAX_PASSWORD_LENGTH, TOTP_CODE_LENGTH} from '@discordia/contracts';
import {
  AuthScreenLayout,
  colors,
  FormActions,
  FormControllerPasswordInputField,
  FormControllerTextInput,
  PrimaryButton,
  SecondaryButton,
  spacing,
  Text,
  useToast,
} from '@discordia/design-system';

import type {TwoFactorSettingsRepository} from '../model/TwoFactorModel';
import {useTwoFactorSettingsViewModel} from '../viewmodel/useTwoFactorSettingsViewModel';
import {AuthenticatorSetup} from './components/AuthenticatorSetup';
import {RecoveryCodesList} from './components/RecoveryCodesList';

// Con pocos códigos conviene regenerar antes de quedarse sin ninguno.
const LOW_RECOVERY_CODES = 3;

export function TwoFactorSettingsScreen({
  repository,
  copyToClipboard,
  onClose,
}: {
  repository: TwoFactorSettingsRepository;
  copyToClipboard: (text: string) => Promise<void>;
  onClose?: () => void;
}) {
  const viewModel = useTwoFactorSettingsViewModel({repository});
  const {phase, status, submitError, setSubmitError} = viewModel;
  const {showToast} = useToast();

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'two-factor-settings-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  const copy = useCallback(
    (text: string, message: string) => {
      copyToClipboard(text)
        .then(() =>
          showToast({tone: 'success', message, testID: 'two-factor-copied'}),
        )
        .catch(() =>
          showToast({message: 'No se pudo copiar. Copialo a mano.'}),
        );
    },
    [copyToClipboard, showToast],
  );

  return (
    <AuthScreenLayout
      title="Verificación en dos pasos"
      subtitle="Además de tu contraseña, al iniciar sesión te vamos a pedir un código de tu app autenticadora."
      footerLinkText="Volver"
      onFooterLinkPress={onClose}>
      <Animated.View entering={FadeInDown.duration(400)}>
        {phase === 'loading' ? (
          <ActivityIndicator
            accessibilityLabel="Cargando"
            color={colors.textMuted}
            style={styles.loading}
          />
        ) : null}

        {phase === 'load-error' ? (
          <View style={styles.section}>
            <Text variant="body">
              No pudimos cargar el estado de la verificación en dos pasos.
            </Text>
            <PrimaryButton title="Reintentar" onPress={viewModel.reload} />
          </View>
        ) : null}

        {phase === 'disabled' ? (
          <View style={styles.section}>
            <Text variant="body" testID="two-factor-status">
              Desactivada. Si alguien consigue tu contraseña, puede entrar a tu
              cuenta.
            </Text>
            <PrimaryButton
              title="Activar"
              onPress={() => void viewModel.startSetup()}
              loading={viewModel.startingSetup}
              testID="two-factor-enable"
            />
          </View>
        ) : null}

        {phase === 'setup' && viewModel.setup ? (
          <>
            <AuthenticatorSetup
              setup={viewModel.setup}
              onCopySecret={secret => copy(secret, 'Clave copiada.')}
            />
            <FormControllerTextInput
              control={viewModel.confirmControl}
              name="code"
              label="CÓDIGO"
              testID="text-input-two-factor-confirm"
              placeholder="123456"
              hint="El código cambia cada 30 segundos."
              editable={!viewModel.confirming}
              autocomplete="one-time-code"
              keyboardType="number-pad"
              maxLength={TOTP_CODE_LENGTH}
              onSubmitEditing={() => void viewModel.confirmSetup()}
            />
            <FormActions
              onCancel={viewModel.cancelSetup}
              cancelTitle="Cancelar"
              onSubmit={viewModel.confirmSetup}
              submitTitle="Activar"
              submitTestID="two-factor-confirm"
              isSubmitting={viewModel.confirming}
            />
          </>
        ) : null}

        {phase === 'recovery-codes' ? (
          <RecoveryCodesList
            codes={viewModel.recoveryCodes}
            onCopy={text => copy(text, 'Códigos copiados.')}
            onDone={viewModel.acknowledgeRecoveryCodes}
          />
        ) : null}

        {phase === 'enabled' && status ? (
          <View style={styles.section}>
            <Text
              variant="body"
              style={styles.enabled}
              testID="two-factor-status">
              Activada.
            </Text>
            <Text
              variant="body"
              style={
                status.remainingRecoveryCodes <= LOW_RECOVERY_CODES
                  ? styles.lowCodes
                  : undefined
              }
              testID="two-factor-remaining-codes">
              {`Te quedan ${status.remainingRecoveryCodes} códigos de recuperación.`}
            </Text>

            {viewModel.passwordAction ? (
              <>
                <Text variant="body">
                  {viewModel.passwordAction === 'disable'
                    ? 'Para desactivarla, confirmá tu contraseña.'
                    : 'Para generar códigos nuevos, confirmá tu contraseña. Los anteriores dejan de servir.'}
                </Text>
                <FormControllerPasswordInputField
                  control={viewModel.passwordControl}
                  name="password"
                  label="CONTRASEÑA"
                  testID="text-input-two-factor-password"
                  placeholder=""
                  hint="Tu contraseña actual."
                  editable={!viewModel.submittingPassword}
                  autocomplete="password"
                  maxLength={MAX_PASSWORD_LENGTH}
                />
                <FormActions
                  onCancel={viewModel.cancelPassword}
                  cancelTitle="Cancelar"
                  onSubmit={viewModel.submitPassword}
                  submitTitle={
                    viewModel.passwordAction === 'disable'
                      ? 'Desactivar'
                      : 'Generar códigos'
                  }
                  submitTestID="two-factor-password-submit"
                  isSubmitting={viewModel.submittingPassword}
                />
              </>
            ) : (
              <>
                <SecondaryButton
                  title="Generar códigos de recuperación nuevos"
                  onPress={() => viewModel.askPassword('regenerate')}
                  testID="two-factor-regenerate"
                />
                <SecondaryButton
                  title="Desactivar"
                  textColor={colors.danger}
                  onPress={() => viewModel.askPassword('disable')}
                  testID="two-factor-disable"
                />
              </>
            )}
          </View>
        ) : null}
      </Animated.View>
    </AuthScreenLayout>
  );
}

const styles = StyleSheet.create({
  loading: {
    marginVertical: spacing.lg,
  },
  section: {
    gap: spacing.md,
    marginTop: spacing.md,
  },
  enabled: {
    color: colors.success,
    fontWeight: '600',
  },
  lowCodes: {
    color: colors.warning,
  },
});
