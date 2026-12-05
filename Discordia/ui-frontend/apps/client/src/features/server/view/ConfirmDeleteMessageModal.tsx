import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CloseButton,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../shared/components/FadeModal';
import type {ChatMessage} from '../model/ServerModel';

type ConfirmDeleteMessageModalProps = {
  /** Mensaje a eliminar; `null` oculta el modal. */
  message: ChatMessage | null;
  error?: string | null;
  isDeleting: boolean;
  onConfirm: () => void;
  onCancel: () => void;
  onErrorDismiss: () => void;
  testID?: string;
};

/**
 * Confirmación de eliminar un mensaje (canal o MD). La acción no se deshace,
 * así que el menú del mensaje no borra de una: pide confirmación antes de
 * mandar el frame por WebSocket.
 */
export function ConfirmDeleteMessageModal({
  message,
  error,
  isDeleting,
  onConfirm,
  onCancel,
  onErrorDismiss,
  testID = 'confirm-delete-message-modal',
}: ConfirmDeleteMessageModalProps) {
  if (!message) {
    return null;
  }

  return (
    <FadeModal
      visible
      onClose={onCancel}
      testID={testID}
      backdropTestID={`${testID}-backdrop`}
      feedback={
        error
          ? {
              message: error,
              onDismiss: onErrorDismiss,
              testID: `${testID}-error`,
            }
          : null
      }>
      <View style={styles.card} testID={`${testID}-card`}>
        <CloseButton onClose={onCancel} testID={`${testID}-close`} />

        <Text variant="title">Eliminar mensaje</Text>
        <Text variant="subtitle">
          ¿Eliminar el mensaje de {message.authorName}?
        </Text>

        <View style={styles.preview}>
          <Text variant="body" numberOfLines={3}>
            {message.text}
          </Text>
        </View>

        <Text variant="muted" style={styles.warning}>
          Esta acción no se puede deshacer.
        </Text>

        <View style={styles.actions}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cancelar"
            style={({pressed}) => [
              styles.cancelButton,
              pressed && styles.buttonPressed,
            ]}
            onPress={onCancel}
            disabled={isDeleting}
            testID={`${testID}-cancel`}>
            <Text variant="button" style={styles.buttonText}>
              Cancelar
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Eliminar mensaje"
            style={({pressed}) => [
              styles.deleteButton,
              (pressed || isDeleting) && styles.buttonPressed,
            ]}
            onPress={onConfirm}
            disabled={isDeleting}
            testID={`${testID}-confirm`}>
            {isDeleting ? (
              <ActivityIndicator color={colors.textPrimary} />
            ) : (
              <Text variant="button" style={styles.buttonText}>
                Eliminar
              </Text>
            )}
          </Pressable>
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
  preview: {
    padding: spacing.sm,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
  },
  warning: {
    marginTop: -spacing.xs,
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
  deleteButton: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.danger,
  },
  buttonText: {
    color: colors.textPrimary,
  },
  buttonPressed: {
    opacity: 0.8,
  },
});
