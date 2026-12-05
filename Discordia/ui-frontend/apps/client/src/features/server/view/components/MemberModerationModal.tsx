import {useState} from 'react';
import {StyleSheet, TextInput, View} from 'react-native';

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
import type {MemberModerationAction} from '../../viewmodel/useMemberModerationViewModel';

type MemberModerationModalProps = {
  action: MemberModerationAction;
  member: ServerMember;
  error: string | null;
  isSubmitting: boolean;
  onConfirm: (reason?: string) => void;
  onCancel: () => void;
  onErrorDismiss: () => void;
  testID?: string;
  /** Si true, muestra un campo para ingresar la razón de la acción de moderación. */
  requireReason?: boolean;
};

/**
 * Confirmación de expulsar o banear a un miembro. Ambas acciones sacan al
 * usuario del servidor, pero solo el ban le impide volver por invitación, así
 * que cada una explica su consecuencia antes de enviar.
 *
 * Usa `FadeModal` (Modal de React Native) y no `FormModal`: el panel de
 * ajustes es solo una columna y el `absoluteFill` de `FormModal` oscurecería
 * esa columna en vez de la pantalla completa.
 */
export function MemberModerationModal({
  action,
  member,
  error,
  isSubmitting,
  onConfirm,
  onCancel,
  onErrorDismiss,
  testID = 'member-moderation-modal',
  requireReason = false,
}: MemberModerationModalProps) {
  const copy = COPY[action];
  const [reason, setReason] = useState('');

  const handleConfirm = () => {
    onConfirm(requireReason ? reason : undefined);
  };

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

        <Text variant="title">{copy.title}</Text>
        <Text variant="subtitle">{copy.question(member.name)}</Text>
        {member.username ? (
          <Text variant="muted">@{member.username}</Text>
        ) : null}
        <Text variant="body" style={styles.description}>
          {copy.description}
        </Text>

        {requireReason && (
          <View style={styles.reasonInput}>
            <Text variant="label">Razón (opcional):</Text>
            <TextInput
              style={styles.reasonTextInput}
              value={reason}
              onChangeText={setReason}
              placeholder="Ej: Spam, insultos, etc."
              placeholderTextColor={colors.textMuted}
              maxLength={280}
              testID={`${testID}-reason-input`}
            />
          </View>
        )}

        <FormActions
          cancelTitle="Cancelar"
          onCancel={onCancel}
          submitTitle={copy.submitTitle}
          submitTestID={`${testID}-confirm`}
          isSubmitting={isSubmitting}
          onSubmit={handleConfirm}
        />
      </View>
    </FadeModal>
  );
}

const COPY: Record<
  MemberModerationAction,
  {
    title: string;
    question: (name: string) => string;
    description: string;
    submitTitle: string;
  }
> = {
  kick: {
    title: 'Expulsar miembro',
    question: name => `¿Expulsar a ${name}?`,
    description:
      'Saldrá del servidor, pero podrá volver a entrar si recibe una invitación.',
    submitTitle: 'Expulsar',
  },
  ban: {
    title: 'Banear usuario',
    question: name => `¿Banear a ${name}?`,
    description:
      'Se expulsa del servidor y no podrá volver a entrar por invitación hasta que se levante el ban.',
    submitTitle: 'Banear',
  },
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
  reasonInput: {
    gap: spacing.xs,
  },
  reasonTextInput: {
    padding: spacing.sm,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    color: colors.textPrimary,
    minHeight: 40,
  },
});
