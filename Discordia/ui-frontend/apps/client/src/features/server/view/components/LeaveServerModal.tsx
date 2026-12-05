import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CloseButton,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../../shared/components/FadeModal';
import type {ServerSummary} from '../../model/ServerModel';
import type {LeaveServerStep} from '../../viewmodel/useLeaveServerViewModel';

type LeaveServerModalProps = {
  server: ServerSummary | null;
  step: LeaveServerStep;
  isLeaving: boolean;
  error: string | null;
  onConfirm: () => void;
  onCancel: () => void;
  /** Lleva a los ajustes, donde el propietario puede eliminar el servidor. */
  onOpenSettings: (serverId: string) => void;
  testID?: string;
};

/**
 * Confirmación de abandonar un servidor. Al propietario no le ofrece salir: le
 * explica que antes tiene que transferir la propiedad o eliminar el servidor.
 * Usa `FadeModal` por el mismo motivo que `ConfirmDeleteModal`: se abre desde
 * el sidebar y tiene que oscurecer la pantalla completa.
 */
export function LeaveServerModal({
  server,
  step,
  isLeaving,
  error,
  onConfirm,
  onCancel,
  onOpenSettings,
  testID = 'leave-server-modal',
}: LeaveServerModalProps) {
  if (!server) {
    return null;
  }

  const isOwner = step === 'ownerBlocked';

  return (
    <FadeModal
      visible
      onClose={onCancel}
      testID={testID}
      backdropTestID={`${testID}-backdrop`}>
      <View style={styles.card} testID={`${testID}-card`}>
        <CloseButton onClose={onCancel} testID={`${testID}-close`} />

        <Text variant="title">
          {isOwner ? 'No podés abandonar tu servidor' : 'Abandonar servidor'}
        </Text>
        {isOwner ? (
          <Text variant="body" style={styles.description}>
            Sos el propietario de {server.name}. Para salir, primero transferí
            la propiedad a otro miembro o eliminá el servidor.
          </Text>
        ) : (
          <>
            <Text variant="subtitle">¿Abandonar {server.name}?</Text>
            <Text variant="body" style={styles.description}>
              Vas a dejar de ver sus canales. Para volver a entrar vas a
              necesitar una nueva invitación.
            </Text>
          </>
        )}

        {error ? (
          <Text
            variant="body"
            accessibilityRole="alert"
            style={styles.error}
            testID={`${testID}-error`}>
            {error}
          </Text>
        ) : null}

        <View style={styles.actions}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cancelar"
            style={({pressed}) => [
              styles.cancelButton,
              pressed && styles.buttonPressed,
            ]}
            onPress={onCancel}
            disabled={isLeaving}
            testID={`${testID}-cancel`}>
            <Text variant="button" style={styles.buttonText}>
              Cancelar
            </Text>
          </Pressable>
          {isOwner ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Ir a ajustes del servidor"
              style={({pressed}) => [
                styles.settingsButton,
                pressed && styles.buttonPressed,
              ]}
              onPress={() => onOpenSettings(server.id)}
              testID={`${testID}-settings`}>
              <Text variant="button" style={styles.buttonText}>
                Ir a ajustes
              </Text>
            </Pressable>
          ) : (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Abandonar servidor"
              style={({pressed}) => [
                styles.leaveButton,
                (pressed || isLeaving) && styles.buttonPressed,
              ]}
              onPress={onConfirm}
              disabled={isLeaving}
              testID={`${testID}-confirm`}>
              {isLeaving ? (
                <ActivityIndicator color={colors.textPrimary} />
              ) : (
                <Text variant="button" style={styles.buttonText}>
                  Abandonar
                </Text>
              )}
            </Pressable>
          )}
        </View>
      </View>
    </FadeModal>
  );
}

const styles = StyleSheet.create({
  card: {
    width: 480,
    maxWidth: '92%',
    gap: spacing.md,
    padding: spacing.xl,
    paddingTop: spacing.xl + spacing.md,
    backgroundColor: colors.card,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    zIndex: 1,
  },
  description: {
    color: colors.textMuted,
  },
  error: {
    color: colors.danger,
  },
  actions: {
    flexDirection: 'row',
    alignItems: 'stretch',
    gap: spacing.md,
  },
  cancelButton: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  leaveButton: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.danger,
  },
  settingsButton: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.accent,
  },
  buttonText: {
    color: colors.textPrimary,
  },
  buttonPressed: {
    opacity: 0.8,
  },
});
