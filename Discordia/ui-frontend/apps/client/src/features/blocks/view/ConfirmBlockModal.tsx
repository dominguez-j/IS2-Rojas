import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CloseButton,
  Icon,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../shared/components/FadeModal';

export function ConfirmBlockModal({
  visible,
  name,
  busy = false,
  error = null,
  onConfirm,
  onCancel,
  onErrorDismiss,
}: {
  visible: boolean;
  name: string;
  busy?: boolean;
  error?: string | null;
  onConfirm: () => void;
  onCancel: () => void;
  onErrorDismiss: () => void;
}) {
  return (
    <FadeModal
      visible={visible}
      onClose={onCancel}
      testID="confirm-block-modal"
      backdropTestID="confirm-block-backdrop"
      feedback={
        error
          ? {
              message: error,
              onDismiss: onErrorDismiss,
              testID: 'confirm-block-error',
            }
          : null
      }>
      <View style={styles.card} testID="confirm-block-card">
        <CloseButton onClose={onCancel} testID="confirm-block-close" />
        <View style={styles.heading}>
          <View style={styles.iconBadge}>
            <Icon name="block" color={colors.danger} width={24} height={24} />
          </View>
          <View style={styles.headingCopy}>
            <Text variant="title">Bloquear usuario</Text>
            <Text variant="body" style={styles.question}>
              ¿Querés bloquear a {name}?
            </Text>
          </View>
        </View>

        <View style={styles.notice}>
          <Icon name="lock" color={colors.danger} width={20} height={20} />
          <View style={styles.noticeCopy}>
            <Text variant="label" style={styles.noticeTitle}>
              Qué cambia
            </Text>
            <Text variant="body" style={styles.description}>
              Ninguno de los dos podrá iniciar mensajes directos ni llamadas
              privadas mientras el bloqueo esté activo. El historial anterior se
              conserva.
            </Text>
            <Text variant="muted">
              Podés revertirlo más tarde desde Usuarios bloqueados.
            </Text>
          </View>
        </View>

        <View style={styles.actions}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cancelar bloqueo"
            accessibilityState={{disabled: busy}}
            disabled={busy}
            onPress={onCancel}
            style={({pressed}) => [
              styles.cancelButton,
              pressed && !busy ? styles.pressed : null,
              busy ? styles.disabled : null,
            ]}>
            <Text variant="button" style={styles.cancelText}>
              Cancelar
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={
              busy ? 'Bloqueando usuario' : 'Bloquear usuario'
            }
            accessibilityState={{disabled: busy, busy}}
            testID="confirm-block-confirm"
            disabled={busy}
            onPress={onConfirm}
            style={({pressed}) => [
              styles.confirmButton,
              pressed && !busy ? styles.pressed : null,
              busy ? styles.disabled : null,
            ]}>
            {busy ? (
              <ActivityIndicator color={colors.textPrimary} />
            ) : (
              <>
                <Icon
                  name="block"
                  color={colors.textPrimary}
                  width={18}
                  height={18}
                />
                <Text variant="button" style={styles.confirmText}>
                  Bloquear
                </Text>
              </>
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
    gap: spacing.lg,
    padding: spacing.xl,
    paddingTop: spacing.xl + spacing.md,
    backgroundColor: colors.card,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    zIndex: 1,
  },
  heading: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    paddingRight: spacing.md,
  },
  iconBadge: {
    width: 48,
    height: 48,
    flexShrink: 0,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.dangerSurface,
  },
  headingCopy: {
    flex: 1,
    minWidth: 0,
    gap: spacing.xs,
  },
  question: {
    color: colors.textMuted,
  },
  notice: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: spacing.sm,
    padding: spacing.md,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  noticeCopy: {
    flex: 1,
    gap: spacing.xs,
  },
  noticeTitle: {
    color: colors.textPrimary,
    fontWeight: '700',
  },
  description: {
    color: colors.textMuted,
  },
  actions: {
    flexDirection: 'row',
    gap: spacing.md,
  },
  cancelButton: {
    flex: 1,
    minHeight: 48,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.button.secondary.background.color,
  },
  confirmButton: {
    flex: 1,
    minHeight: 48,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.danger,
  },
  cancelText: {
    color: colors.textPrimary,
  },
  confirmText: {
    color: colors.textPrimary,
  },
  pressed: {
    opacity: 0.82,
  },
  disabled: {
    opacity: 0.68,
  },
});
