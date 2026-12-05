import {StyleSheet, View} from 'react-native';

import {
  FormActions,
  FormModal,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

type TransferOwnershipConfirmModalProps = {
  serverName: string;
  targetName: string;
  targetUsername: string;
  isSubmitting: boolean;
  onCancel: () => void;
  onConfirm: () => void;
};

export function TransferOwnershipConfirmModal({
  serverName,
  targetName,
  targetUsername,
  isSubmitting,
  onCancel,
  onConfirm,
}: TransferOwnershipConfirmModalProps) {
  return (
    <FormModal
      closeLabel="Cancelar transferencia de propiedad"
      onClose={onCancel}
      testID="transfer-ownership-confirm-modal">
      <View style={styles.content}>
        <Text variant="title">Transferir propiedad</Text>
        <Text variant="body" style={styles.paragraph}>
          ¿Querés transferir <Text style={styles.strong}>{serverName}</Text> a{' '}
          <Text style={styles.strong}>{targetName}</Text> (@{targetUsername})?
        </Text>
        <Text variant="muted" style={styles.paragraph}>
          Le vamos a enviar una solicitud. Si la acepta, pasa a ser el
          propietario y vos quedás como miembro. Hasta que responda, seguís
          siendo el dueño.
        </Text>
        <FormActions
          onCancel={onCancel}
          onSubmit={onConfirm}
          cancelTitle="Cancelar"
          submitTitle="Enviar solicitud"
          submitTestID="transfer-ownership-confirm-button"
          isSubmitting={isSubmitting}
        />
      </View>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  content: {
    width: '100%',
    gap: spacing.md,
  },
  paragraph: {
    lineHeight: 20,
  },
  strong: {
    color: colors.textPrimary,
    fontWeight: '700',
  },
});
