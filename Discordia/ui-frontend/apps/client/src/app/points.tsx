import * as Crypto from 'expo-crypto';
import {useLocalSearchParams, useRouter} from 'expo-router';
import {useMemo} from 'react';

import {useAuth} from '@discordia/auth';

import {HttpPointsRepository} from '../features/points/data/HttpPointsRepository';
import {
  CHECKOUT_RETURN_TO,
  openCheckout,
} from '../features/points/data/openCheckout';
import {pendingCheckout} from '../features/points/data/pendingCheckout';
import {PointsScreen} from '../features/points/view/PointsScreen';

const createIdempotencyKey = () => Crypto.randomUUID();

export default function PointsRoute() {
  const router = useRouter();
  const {apiClient} = useAuth();
  // Mercado Pago vuelve del checkout con el id de la compra en `external_reference`.
  const {external_reference: returnedPurchaseId} = useLocalSearchParams<{
    external_reference?: string;
  }>();
  const repository = useMemo(
    () => new HttpPointsRepository(apiClient, CHECKOUT_RETURN_TO),
    [apiClient],
  );
  const close = () =>
    router.canGoBack() ? router.back() : router.replace('/home');

  return (
    <PointsScreen
      repository={repository}
      openCheckout={openCheckout}
      createIdempotencyKey={createIdempotencyKey}
      pendingCheckout={pendingCheckout}
      returnedPurchaseId={returnedPurchaseId}
      onClose={close}
    />
  );
}
