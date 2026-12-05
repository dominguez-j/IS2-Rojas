import {useEffect, useState} from 'react';
import {ActivityIndicator, StyleSheet, View} from 'react-native';
import Animated, {FadeInDown} from 'react-native-reanimated';

import {
  AuthScreenLayout,
  colors,
  Divider,
  PrimaryButton,
  radii,
  SecondaryButton,
  spacing,
  Text,
  useToast,
} from '@discordia/design-system';

import {
  describeMovement,
  formatPoints,
  formatPrice,
  isRefundable,
  type PendingCheckoutStore,
  type PointsMovement,
  type PointsRepository,
} from '../model/PointsModel';
import {usePointsViewModel} from '../viewmodel/usePointsViewModel';
import {RefundConfirmModal} from './RefundConfirmModal';

export function PointsScreen({
  repository,
  openCheckout,
  createIdempotencyKey,
  pendingCheckout,
  returnedPurchaseId,
  onClose,
}: {
  repository: PointsRepository;
  openCheckout: (url: string) => Promise<void>;
  createIdempotencyKey: () => string;
  pendingCheckout: PendingCheckoutStore;
  returnedPurchaseId?: string;
  onClose?: () => void;
}) {
  const viewModel = usePointsViewModel({
    repository,
    openCheckout,
    createIdempotencyKey,
    pendingCheckout,
    returnedPurchaseId,
  });
  const {outcome, dismissOutcome, submitError, setSubmitError} = viewModel;
  const {showToast} = useToast();
  const [refundCandidate, setRefundCandidate] = useState<PointsMovement | null>(
    null,
  );

  const confirmRefund = async () => {
    if (refundCandidate?.purchaseId) {
      await viewModel.requestRefund(refundCandidate.purchaseId);
    }
    setRefundCandidate(null);
  };

  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'points-error',
        onDismiss: () => setSubmitError(null),
      });
    }
  }, [setSubmitError, showToast, submitError]);

  useEffect(() => {
    if (!outcome) {
      return;
    }
    if (outcome.status === 'approved') {
      showToast({
        tone: 'success',
        message: `¡Listo! Se acreditaron ${formatPoints(outcome.points)}.`,
        testID: 'points-purchase-approved',
        onDismiss: dismissOutcome,
      });
    } else if (outcome.status === 'rejected') {
      showToast({
        message: 'El pago fue rechazado. No se acreditó ningún punto.',
        testID: 'points-purchase-rejected',
        onDismiss: dismissOutcome,
      });
    } else if (outcome.status === 'unconfirmed') {
      // No dice que falló: el pago todavía puede aprobarse, y el usuario no debería pagar de nuevo.
      showToast({
        message:
          'No pudimos confirmar el pago con Mercado Pago. Si se aprueba, los puntos se acreditan solos.',
        testID: 'points-purchase-unconfirmed',
        onDismiss: dismissOutcome,
      });
    } else if (outcome.status === 'refunded') {
      showToast({
        tone: 'success',
        message: `Te devolvimos la plata por Mercado Pago. Se descontaron ${formatPoints(outcome.points)}.`,
        testID: 'points-refund-approved',
        onDismiss: dismissOutcome,
      });
    } else if (outcome.status === 'refund-rejected') {
      showToast({
        message:
          'Mercado Pago rechazó el reembolso. Tus puntos volvieron a tu saldo.',
        testID: 'points-refund-rejected',
        onDismiss: dismissOutcome,
      });
    } else {
      showToast({
        message:
          'El reembolso está en proceso. Mercado Pago te devuelve la plata cuando lo confirme.',
        testID: 'points-refund-in-process',
        onDismiss: dismissOutcome,
      });
    }
  }, [dismissOutcome, outcome, showToast]);

  return (
    <View style={styles.root}>
      <AuthScreenLayout
        title="Puntos"
        subtitle="Comprá puntos para gastar en beneficios de la plataforma, como boostear un servidor."
        footerLinkText="Volver"
        onFooterLinkPress={onClose}>
        <Animated.View entering={FadeInDown.duration(400)}>
          {viewModel.phase === 'loading' ? (
            <ActivityIndicator
              accessibilityLabel="Cargando"
              color={colors.textMuted}
              style={styles.loading}
            />
          ) : null}

          {viewModel.phase === 'load-error' ? (
            <View style={styles.section}>
              <Text variant="body">No pudimos cargar tus puntos.</Text>
              <PrimaryButton title="Reintentar" onPress={viewModel.reload} />
            </View>
          ) : null}

          {viewModel.phase === 'ready' ? (
            <View style={styles.section}>
              <View style={styles.balance}>
                <Text variant="label">SALDO</Text>
                <Text variant="title" testID="points-balance">
                  {formatPoints(viewModel.balance)}
                </Text>
              </View>

              {viewModel.awaitingConfirmation ? (
                <View
                  style={styles.awaiting}
                  testID="points-awaiting-confirmation">
                  <ActivityIndicator color={colors.accent} />
                  <Text variant="body" style={styles.awaitingText}>
                    Esperando la confirmación de Mercado Pago…
                  </Text>
                </View>
              ) : null}

              {viewModel.awaitingRefund ? (
                <View style={styles.awaiting} testID="points-awaiting-refund">
                  <ActivityIndicator color={colors.accent} />
                  <Text variant="body" style={styles.awaitingText}>
                    Esperando que Mercado Pago confirme el reembolso…
                  </Text>
                </View>
              ) : null}

              <Text variant="label">PAQUETES</Text>
              {viewModel.packages.map(pack => (
                <View
                  key={pack.id}
                  style={styles.package}
                  testID={`points-package-${pack.id}`}>
                  <View style={styles.row}>
                    <Text variant="body" style={styles.strong}>
                      {formatPoints(pack.points)}
                    </Text>
                    <Text variant="body">
                      {formatPrice(pack.priceCents, pack.currency)}
                    </Text>
                  </View>
                  <PrimaryButton
                    title="Comprar"
                    accessibilityLabel={`Comprar ${formatPoints(pack.points)}`}
                    onPress={() => void viewModel.buy(pack.id)}
                    loading={viewModel.buyingPackageId === pack.id}
                    disabled={viewModel.buyingPackageId !== null}
                    testID={`points-buy-${pack.id}`}
                  />
                </View>
              ))}

              <Divider />
              <Text variant="label">HISTORIAL</Text>
              {viewModel.history.length === 0 ? (
                <Text variant="muted" testID="points-history-empty">
                  Todavía no compraste puntos.
                </Text>
              ) : (
                viewModel.history.map(movement => (
                  <View
                    key={movement.id}
                    style={styles.movement}
                    testID="points-movement">
                    <View style={styles.row}>
                      <View style={styles.rowText}>
                        <Text variant="body">
                          {describeMovement(movement.reason)}
                        </Text>
                        <Text variant="muted">
                          {new Date(movement.createdAt).toLocaleString('es-AR')}
                        </Text>
                      </View>
                      <Text
                        variant="body"
                        style={[
                          styles.strong,
                          movement.points > 0 ? styles.credit : styles.debit,
                        ]}>
                        {`${movement.points > 0 ? '+' : ''}${movement.points}`}
                      </Text>
                    </View>
                    {isRefundable(movement) ? (
                      <SecondaryButton
                        compact
                        title="Pedir reembolso"
                        accessibilityLabel={`Pedir reembolso de ${formatPoints(movement.points)}`}
                        onPress={() => setRefundCandidate(movement)}
                        disabled={
                          viewModel.refundingPurchaseId !== null ||
                          viewModel.awaitingRefund
                        }
                        testID={`points-refund-${movement.purchaseId}`}
                      />
                    ) : null}
                  </View>
                ))
              )}
            </View>
          ) : null}
        </Animated.View>
      </AuthScreenLayout>
      {refundCandidate ? (
        <RefundConfirmModal
          points={refundCandidate.points}
          isSubmitting={viewModel.refundingPurchaseId !== null}
          onCancel={() => setRefundCandidate(null)}
          onConfirm={() => void confirmRefund()}
        />
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  root: {
    flex: 1,
  },
  loading: {
    marginVertical: spacing.lg,
  },
  section: {
    gap: spacing.md,
  },
  balance: {
    gap: spacing.xs,
  },
  awaiting: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    padding: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  awaitingText: {
    flexShrink: 1,
  },
  package: {
    padding: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.input,
  },
  movement: {
    gap: spacing.sm,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.md,
  },
  rowText: {
    flexShrink: 1,
    gap: spacing.xs,
  },
  strong: {
    fontWeight: '600',
  },
  credit: {
    color: colors.success,
  },
  debit: {
    color: colors.danger,
  },
});
