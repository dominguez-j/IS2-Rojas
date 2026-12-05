import {StyleSheet, View} from 'react-native';

import {
  FormActions,
  FormModal,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

import type {OwnershipTransfer} from '../model/OwnershipTransferModel';

type ReceivedOwnershipTransferModalProps = {
  transfer: OwnershipTransfer;
  isResponding: boolean;
  onAccept: () => void;
  onReject: () => void;
  /** Cerrar sin responder: la solicitud vuelve a aparecer en la próxima consulta. */
  onPostpone: () => void;
};

export function ReceivedOwnershipTransferModal({
  transfer,
  isResponding,
  onAccept,
  onReject,
  onPostpone,
}: ReceivedOwnershipTransferModalProps) {
  return (
    <FormModal
      closeLabel="Decidir después"
      onClose={onPostpone}
      testID="received-ownership-transfer-modal">
      <View style={styles.content}>
        <Text variant="title">Transferencia de propiedad</Text>
        <Text variant="body" style={styles.paragraph}>
          <Text style={styles.strong}>@{transfer.fromUsername}</Text> quiere
          transferirte la propiedad de{' '}
          <Text style={styles.strong}>{transfer.serverName}</Text>.
        </Text>
        <Text variant="muted" style={styles.paragraph}>
          Si aceptás, vas a ser el nuevo propietario del servidor. Si rechazás,
          todo queda como está.
        </Text>
        <FormActions
          onCancel={onReject}
          onSubmit={onAccept}
          cancelTitle="Rechazar"
          submitTitle="Aceptar"
          submitTestID="accept-ownership-transfer-button"
          isSubmitting={isResponding}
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
