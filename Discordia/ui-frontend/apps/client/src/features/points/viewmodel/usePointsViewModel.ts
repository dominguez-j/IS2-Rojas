import {useCallback, useEffect, useRef, useState} from 'react';
import {AppState} from 'react-native';

import {useSubmitError} from '../../../shared/hooks/useSubmitError';
import {
  BalanceRefreshError,
  PackageUnavailableError,
  PaymentProviderUnavailableError,
  PointsAlreadySpentError,
  PurchaseNotFoundError,
  RefundWindowExpiredError,
  type PendingCheckoutStore,
  type PointPackage,
  type PointsMovement,
  type PointsRepository,
  type Purchase,
} from '../model/PointsModel';

export type PointsPhase = 'loading' | 'load-error' | 'ready';

/**
 * Resultado de una espera, para avisarle al usuario una vez. En la compra: se resolvió o Mercado
 * Pago no la confirmó a tiempo (`unconfirmed`), en cuyo caso el backend acredita igual si se
 * aprueba. En el reembolso: se devolvió la plata, se rechazó (y volvieron los puntos) o sigue en
 * proceso, que el backend termina solo cuando Mercado Pago lo confirme.
 */
export type PurchaseOutcome =
  | {status: 'approved' | 'rejected'; points: number}
  | {status: 'unconfirmed'}
  | {status: 'refunded'; points: number}
  | {status: 'refund-rejected' | 'refund-in-process'};

/** Qué se espera de la compra: que se pague, o que se resuelva su reembolso. */
type Awaiting = {purchaseId: string; kind: 'purchase' | 'refund'};

const POLL_INTERVAL_MS = 2000;
// Unos 7 segundos de espera activa (consultas a los 0, 2, 4 y 6 s) cada vez que la app queda en
// primer plano: alcanza para el caso común en que el webhook ya llegó al volver del checkout.
const MAX_POLLS = 4;

const KNOWN_ERRORS = [
  PaymentProviderUnavailableError,
  PackageUnavailableError,
  PointsAlreadySpentError,
  RefundWindowExpiredError,
  BalanceRefreshError,
];

// Fuera del hook para que `setSubmitError` sea estable y no reinicie la espera de la compra.
function knownErrorMessage(error: unknown): string | null {
  return KNOWN_ERRORS.some(known => error instanceof known)
    ? (error as Error).message
    : null;
}

type Options = {
  repository: PointsRepository;
  openCheckout: (url: string) => Promise<void>;
  createIdempotencyKey: () => string;
  pendingCheckout: PendingCheckoutStore;
  /** Compra a la que vuelve el usuario desde el checkout (`external_reference` en web). */
  returnedPurchaseId?: string;
  pollIntervalMs?: number;
  maxPolls?: number;
};

/**
 * Los puntos los acredita el backend cuando Mercado Pago le confirma el pago: la vuelta del
 * checkout no prueba nada. Por eso, mientras haya una compra `pending`, la pantalla consulta su
 * estado hasta que se resuelva y recién ahí muestra el resultado y recarga saldo e historial. Un
 * reembolso en `refund_pending` se espera igual.
 *
 * La espera solo corre con la app en primer plano. En Android el checkout se abre en un navegador
 * encima de la app y `openCheckout` resuelve apenas lo abre, no al cerrarlo: si la espera corriera
 * de fondo, se agotaría (y avisaría) mientras el usuario todavía paga. Por eso se pausa al pasar a
 * segundo plano y arranca una ventana nueva al volver.
 */
export function usePointsViewModel({
  repository,
  openCheckout,
  createIdempotencyKey,
  pendingCheckout,
  returnedPurchaseId,
  pollIntervalMs = POLL_INTERVAL_MS,
  maxPolls = MAX_POLLS,
}: Options) {
  const [phase, setPhase] = useState<PointsPhase>('loading');
  const [packages, setPackages] = useState<PointPackage[]>([]);
  const [balance, setBalance] = useState(0);
  const [history, setHistory] = useState<PointsMovement[]>([]);
  const [buyingPackageId, setBuyingPackageId] = useState<string | null>(null);
  const [refundingPurchaseId, setRefundingPurchaseId] = useState<string | null>(
    null,
  );
  // Sin `external_reference` (el usuario volvió por su cuenta) se retoma la última compra mandada
  // a pagar, para informar el resultado aunque Mercado Pago no haya redirigido.
  const [awaiting, setAwaiting] = useState<Awaiting | null>(() => {
    const purchaseId = returnedPurchaseId ?? pendingCheckout.recall();
    return purchaseId ? {purchaseId, kind: 'purchase'} : null;
  });
  const [outcome, setOutcome] = useState<PurchaseOutcome | null>(null);
  const [waitRound, setWaitRound] = useState(0);
  // La clave se conserva hasta que el pedido sale bien: reintentar tras un error de red reutiliza
  // la misma compra en lugar de crear otra.
  const idempotencyKeys = useRef(new Map<string, string>());
  const {submitError, setSubmitError} = useSubmitError(knownErrorMessage);

  const fetchAccount = useCallback(
    () =>
      Promise.all([repository.getBalance(), repository.listHistory()]).then(
        ([currentBalance, movements]) => {
          setBalance(currentBalance);
          setHistory(movements);
        },
      ),
    [repository],
  );

  const fetchAll = useCallback(
    () =>
      Promise.all([repository.listPackages(), fetchAccount()]).then(
        ([available]) => {
          setPackages(available);
          setPhase('ready');
        },
        () => setPhase('load-error'),
      ),
    [fetchAccount, repository],
  );

  useEffect(() => {
    void fetchAll();
  }, [fetchAll]);

  const reload = useCallback(() => {
    setPhase('loading');
    void fetchAll();
  }, [fetchAll]);

  // Deja de esperar: se resolvió fuera de la ventana de espera, o el backend no reconoce la
  // compra (p. ej. es de otra sesión en la misma pestaña) y no se va a resolver nunca.
  const abandon = useCallback(
    (kind: Awaiting['kind']) => {
      if (kind === 'purchase') {
        pendingCheckout.forget();
      }
      setAwaiting(null);
    },
    [pendingCheckout],
  );

  const settle = useCallback(
    (purchase: Purchase, kind: Awaiting['kind']) => {
      const settled =
        kind === 'purchase'
          ? purchaseOutcome(purchase)
          : refundOutcome(purchase);
      if (!settled) {
        return false;
      }
      abandon(kind);
      setOutcome(settled);
      // Sin aviso, el resultado se mostraría con el saldo anterior en pantalla.
      void fetchAccount().catch(() =>
        setSubmitError(new BalanceRefreshError()),
      );
      return true;
    },
    [abandon, fetchAccount, setSubmitError],
  );

  useEffect(() => {
    const subscription = AppState.addEventListener('change', state => {
      if (state === 'active') {
        setWaitRound(round => round + 1);
      }
    });
    return () => subscription.remove();
  }, []);

  useEffect(() => {
    if (!awaiting) {
      return;
    }
    const {purchaseId, kind} = awaiting;
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let polls = 0;

    const poll = async () => {
      // De fondo no se consulta ni se cuenta: la ventana se reinicia al volver a primer plano.
      if (AppState.currentState !== 'active') {
        return;
      }
      polls += 1;
      try {
        const purchase = await repository.getPurchase(purchaseId);
        if (cancelled || settle(purchase, kind)) {
          return;
        }
      } catch (error) {
        if (error instanceof PurchaseNotFoundError) {
          abandon(kind);
          return;
        }
        // Un fallo puntual no corta la espera: se reintenta en el próximo ciclo.
      }
      if (cancelled) {
        return;
      }
      if (polls >= maxPolls) {
        abandon(kind);
        setOutcome({
          status: kind === 'purchase' ? 'unconfirmed' : 'refund-in-process',
        });
        return;
      }
      timer = setTimeout(() => void poll(), pollIntervalMs);
    };

    void poll();
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [
    abandon,
    awaiting,
    maxPolls,
    pollIntervalMs,
    repository,
    settle,
    waitRound,
  ]);

  const buy = useCallback(
    async (packageId: string) => {
      setSubmitError(null);
      setOutcome(null);
      setBuyingPackageId(packageId);
      const keys = idempotencyKeys.current;
      const key = keys.get(packageId) ?? createIdempotencyKey();
      keys.set(packageId, key);
      try {
        const purchase = await repository.createPurchase(packageId, key);
        keys.delete(packageId);
        if (!purchase.checkoutUrl) {
          throw new PaymentProviderUnavailableError();
        }
        // Se recuerda antes de abrir porque en web el checkout descarga la página. La espera
        // arranca después: en iOS `openCheckout` resuelve al cerrar el navegador; en Android
        // resuelve enseguida, pero la espera queda en pausa mientras la app está de fondo.
        pendingCheckout.remember(purchase.id);
        await openCheckout(purchase.checkoutUrl);
        setAwaiting({purchaseId: purchase.id, kind: 'purchase'});
      } catch (error) {
        setSubmitError(error);
      } finally {
        setBuyingPackageId(null);
      }
    },
    [
      createIdempotencyKey,
      openCheckout,
      pendingCheckout,
      repository,
      setSubmitError,
    ],
  );

  // Los puntos se descuentan apenas el backend acepta el pedido, así que el saldo se recarga
  // enseguida aunque Mercado Pago todavía no haya confirmado la devolución.
  const requestRefund = useCallback(
    async (purchaseId: string) => {
      setSubmitError(null);
      setOutcome(null);
      setRefundingPurchaseId(purchaseId);
      try {
        const purchase = await repository.requestRefund(purchaseId);
        if (!settle(purchase, 'refund')) {
          setAwaiting({purchaseId, kind: 'refund'});
          void fetchAccount().catch(() => undefined);
        }
      } catch (error) {
        setSubmitError(error);
      } finally {
        setRefundingPurchaseId(null);
      }
    },
    [fetchAccount, repository, setSubmitError, settle],
  );

  const dismissOutcome = useCallback(() => setOutcome(null), []);

  return {
    phase,
    packages,
    balance,
    history,
    buyingPackageId,
    refundingPurchaseId,
    awaitingConfirmation: awaiting?.kind === 'purchase',
    awaitingRefund: awaiting?.kind === 'refund',
    outcome,
    submitError,
    setSubmitError,
    reload,
    buy,
    requestRefund,
    dismissOutcome,
  };
}

function purchaseOutcome(purchase: Purchase): PurchaseOutcome | null {
  if (purchase.status === 'pending') {
    return null;
  }
  // Una compra que ya pasó a reembolso se cobró: para quien volvía del pago, quedó aprobada.
  return {
    status: purchase.status === 'rejected' ? 'rejected' : 'approved',
    points: purchase.points,
  };
}

function refundOutcome(purchase: Purchase): PurchaseOutcome | null {
  if (purchase.status === 'refund_pending') {
    return null;
  }
  // Vuelve `approved` cuando Mercado Pago rechazó la devolución y el backend devolvió los puntos.
  return purchase.status === 'refunded'
    ? {status: 'refunded', points: purchase.points}
    : {status: 'refund-rejected'};
}
