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

/** Categoría que se está por eliminar. `channelCount` aclara cuántos canales pasan a general. */
export type ConfirmDeleteTarget = {
  name: string;
  channelCount: number;
};

type ConfirmDeleteModalProps = {
  target: ConfirmDeleteTarget | null;
  error?: string | null;
  isDeleting: boolean;
  onConfirm: () => void;
  onCancel: () => void;
  onErrorDismiss: () => void;
  testID?: string;
};

/**
 * Confirmación de eliminar una categoría. La acción no se deshace
 * y sus canales pasan a la sección general, así que el tacho no
 * borra de una: pide confirmación antes de pegarle al backend.
 *
 * Usa `FadeModal` (Modal de React Native) y no `FormModal`: el sidebar es solo
 * una columna del home, así que el `absoluteFill` de `FormModal` oscurecería esa
 * columna en vez de la pantalla completa (mismo criterio que
 * `MemberModerationModal`).
 */
export function ConfirmDeleteModal({
  target,
  error,
  isDeleting,
  onConfirm,
  onCancel,
  onErrorDismiss,
  testID = 'confirm-delete-modal',
}: ConfirmDeleteModalProps) {
  if (!target) {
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

        <Text variant="title">{COPY.title}</Text>
        <Text variant="subtitle">{COPY.question(target.name)}</Text>
        <Text variant="body" style={styles.description}>
          {COPY.description(target.channelCount)}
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
            <Text variant="button" style={styles.cancelButtonText}>
              Cancelar
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={COPY.submitTitle}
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
              <Text variant="button" style={styles.deleteButtonText}>
                {COPY.submitTitle}
              </Text>
            )}
          </Pressable>
        </View>
      </View>
    </FadeModal>
  );
}

const COPY = {
  title: 'Eliminar categoría',
  question: (name: string) => `¿Eliminar la categoría ${name}?`,
  description: (channelCount: number) =>
    channelCount === 1
      ? 'Su único canal pasará a la sección general. Esta acción no se puede deshacer.'
      : `Sus ${channelCount} canales pasarán a la sección general. Esta acción no se puede deshacer.`,
  submitTitle: 'Eliminar categoría',
};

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
  cancelButtonText: {
    color: colors.textPrimary,
  },
  deleteButton: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.danger,
  },
  deleteButtonText: {
    color: colors.textPrimary,
  },
  buttonPressed: {
    opacity: 0.8,
  },
});
