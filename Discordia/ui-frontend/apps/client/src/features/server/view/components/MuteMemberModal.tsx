import {useState} from 'react';
import {Pressable, StyleSheet, TextInput, View} from 'react-native';

import {
  CloseButton,
  FormActions,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../../shared/components/FadeModal';
import type {ServerMember} from '../../model/ServerModel';
import {MUTE_DURATIONS} from '../../viewmodel/useMuteMemberViewModel';

type MuteMemberModalProps = {
  member: ServerMember;
  error: string | null;
  isSubmitting: boolean;
  onConfirm: (durationSeconds: number, reason: string) => void;
  onCancel: () => void;
  onErrorDismiss: () => void;
  testID?: string;
};

/**
 * Confirmación de silenciar temporalmente a un miembro. Ofrece las duraciones
 * predefinidas y explica que el miembro recupera el envío al vencer (o antes si
 * se levanta el silencio).
 */
export function MuteMemberModal({
  member,
  error,
  isSubmitting,
  onConfirm,
  onCancel,
  onErrorDismiss,
  testID = 'mute-member-modal',
}: MuteMemberModalProps) {
  const [selectedSeconds, setSelectedSeconds] = useState<number>(
    MUTE_DURATIONS[2].seconds,
  );
  const [reason, setReason] = useState('');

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

        <Text variant="title">Silenciar miembro</Text>
        <Text variant="subtitle">
          ¿Cuánto tiempo silenciar a {member.name}?
        </Text>
        {member.username ? (
          <Text variant="muted">@{member.username}</Text>
        ) : null}

        <View style={styles.durations}>
          {MUTE_DURATIONS.map(option => {
            const selected = option.seconds === selectedSeconds;
            return (
              <Pressable
                key={option.seconds}
                accessibilityRole="button"
                accessibilityState={{selected}}
                style={[styles.duration, selected && styles.durationSelected]}
                onPress={() => setSelectedSeconds(option.seconds)}
                disabled={isSubmitting}
                testID={`${testID}-duration-${option.seconds}`}>
                <Text
                  variant="body"
                  style={selected ? styles.durationLabelSelected : undefined}>
                  {option.label}
                </Text>
              </Pressable>
            );
          })}
        </View>

        <Text variant="body" style={styles.description}>
          No podrá enviar mensajes hasta que venza el silencio. Podés levantarlo
          antes desde la lista de miembros.
        </Text>
        <Text variant="label">Razón (opcional)</Text>
        <TextInput
          style={styles.reasonInput}
          value={reason}
          onChangeText={setReason}
          placeholder="Ej: Spam, insultos, etc."
          placeholderTextColor={colors.textMuted}
          maxLength={280}
          testID={`${testID}-reason-input`}
        />

        <FormActions
          cancelTitle="Cancelar"
          onCancel={onCancel}
          submitTitle="Silenciar"
          submitTestID={`${testID}-confirm`}
          isSubmitting={isSubmitting}
          onSubmit={() => onConfirm(selectedSeconds, reason)}
        />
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
  durations: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.xs,
  },
  duration: {
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.sm,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  durationSelected: {
    backgroundColor: colors.accent,
    borderColor: colors.accent,
  },
  durationLabelSelected: {
    color: colors.accentText,
    fontWeight: '600',
  },
  description: {
    color: colors.textMuted,
  },
  reasonInput: {
    padding: spacing.sm,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    color: colors.textPrimary,
    minHeight: 40,
  },
});
