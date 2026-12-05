import {ActivityIndicator, Pressable, StyleSheet, View} from 'react-native';

import {
  CloseButton,
  Text,
  TextField,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../../shared/components/FadeModal';
import type {ReportTarget} from '../../viewmodel/useReportModal';

type ReportModalProps = {
  /** Contenido a reportar; `null` oculta el modal. */
  target: ReportTarget | null;
  reason: string;
  onChangeReason: (text: string) => void;
  submitting: boolean;
  error?: string | null;
  onSubmit: () => void;
  onCancel: () => void;
  testID?: string;
};

/**
 * Alta de un reporte: el usuario describe el motivo y lo envía. Lo usan el menú
 * de un mensaje y el de un miembro; el destino y el texto cambian según el tipo.
 */
export function ReportModal({
  target,
  reason,
  onChangeReason,
  submitting,
  error,
  onSubmit,
  onCancel,
  testID = 'report-modal',
}: ReportModalProps) {
  if (!target) {
    return null;
  }

  return (
    <FadeModal
      visible
      onClose={onCancel}
      testID={testID}
      backdropTestID={`${testID}-backdrop`}>
      <View style={styles.card} testID={`${testID}-card`}>
        <CloseButton onClose={onCancel} testID={`${testID}-close`} />

        <Text variant="title">Reportar</Text>
        <Text variant="subtitle">Vas a reportar {target.label}.</Text>

        <TextField
          label="Motivo"
          placeholder="¿Qué está pasando?"
          value={reason}
          onChangeText={onChangeReason}
          multiline
          numberOfLines={4}
          maxLength={512}
          testID={`${testID}-reason`}
        />

        {error ? (
          <Text variant="muted" style={styles.error} testID={`${testID}-error`}>
            {error}
          </Text>
        ) : null}

        <View style={styles.actions}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cancelar reporte"
            style={({pressed}) => [
              styles.cancelButton,
              pressed && styles.buttonPressed,
            ]}
            onPress={onCancel}
            disabled={submitting}
            testID={`${testID}-cancel`}>
            <Text variant="button" style={styles.buttonText}>
              Cancelar
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Enviar reporte"
            style={({pressed}) => [
              styles.submitButton,
              (pressed || submitting) && styles.buttonPressed,
            ]}
            onPress={onSubmit}
            disabled={submitting}
            testID={`${testID}-submit`}>
            {submitting ? (
              <ActivityIndicator color={colors.accentText} />
            ) : (
              <Text variant="button" style={styles.buttonText}>
                Enviar reporte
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
  error: {
    color: colors.danger,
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
  submitButton: {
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
