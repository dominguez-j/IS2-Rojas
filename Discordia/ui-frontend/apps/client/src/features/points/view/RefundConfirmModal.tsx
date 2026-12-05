import {StyleSheet, View} from 'react-native';

import {
  FormActions,
  FormModal,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

import {formatPoints} from '../model/PointsModel';

type RefundConfirmModalProps = {
  points: number;
  isSubmitting: boolean;
  onCancel: () => void;
  onConfirm: () => void;
};

export function RefundConfirmModal({
  points,
  isSubmitting,
  onCancel,
  onConfirm,
}: RefundConfirmModalProps) {
  return (
    <FormModal
      closeLabel="Cancelar reembolso"
      onClose={onCancel}
      testID="points-refund-confirm-modal">
      <View style={styles.content}>
        <Text variant="title">Pedir reembolso</Text>
        <Text variant="body" style={styles.paragraph}>
          ¿Querés que te devolvamos la plata de la compra de{' '}
          <Text style={styles.strong}>{formatPoints(points)}</Text>?
        </Text>
        <Text variant="muted" style={styles.paragraph}>
          Te descontamos esos puntos ahora y Mercado Pago te devuelve el total
          por el mismo medio con el que pagaste. Si la devolución se rechaza,
          los puntos vuelven a tu saldo.
        </Text>
        <FormActions
          onCancel={onCancel}
          onSubmit={onConfirm}
          cancelTitle="Cancelar"
          submitTitle="Pedir reembolso"
          submitTestID="points-refund-confirm-button"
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
