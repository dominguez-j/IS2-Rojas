import type {PurchaseStatus} from '@discordia/contracts';

export type PointPackage = {
  id: string;
  points: number;
  priceCents: number;
  currency: string;
};

export type PointsMovement = {
  id: string;
  points: number;
  reason: string;
  createdAt: string;
  purchaseId: string | null;
  refundableUntil: string | null;
};

export type Purchase = {
  id: string;
  points: number;
  status: PurchaseStatus;
  checkoutUrl: string | null;
};

export interface PointsRepository {
  listPackages(): Promise<PointPackage[]>;
  getBalance(): Promise<number>;
  listHistory(): Promise<PointsMovement[]>;
  /** Repetir con la misma clave devuelve la misma compra en lugar de crear otra. */
  createPurchase(packageId: string, idempotencyKey: string): Promise<Purchase>;
  getPurchase(purchaseId: string): Promise<Purchase>;
  /** Pide el reembolso total; la compra vuelve con `refunded`, `refund_pending` o `approved`. */
  requestRefund(purchaseId: string): Promise<Purchase>;
}

/**
 * Compra que se mandó a pagar y todavía no se resolvió. Mercado Pago solo vuelve a la app sola
 * con un pago aprobado: tras un rechazo el usuario se queda en el checkout y regresa por su cuenta,
 * sin `external_reference`, así que la pantalla necesita recordar qué compra estaba esperando.
 */
export interface PendingCheckoutStore {
  remember(purchaseId: string): void;
  recall(): string | null;
  forget(): void;
}

export class PaymentProviderUnavailableError extends Error {
  constructor() {
    super(
      'No pudimos conectarnos con Mercado Pago. Intentá de nuevo en unos minutos.',
    );
    this.name = 'PaymentProviderUnavailableError';
  }
}

export class PackageUnavailableError extends Error {
  constructor() {
    super('Ese paquete ya no está a la venta.');
    this.name = 'PackageUnavailableError';
  }
}

/** La compra se resolvió, pero no se pudo volver a pedir el saldo: el que se ve está viejo. */
export class BalanceRefreshError extends Error {
  constructor() {
    super(
      'La compra se procesó, pero no pudimos actualizar tu saldo. Volvé a abrir la pantalla para verlo.',
    );
    this.name = 'BalanceRefreshError';
  }
}

export class PurchaseNotFoundError extends Error {
  constructor() {
    super('La compra no existe.');
    this.name = 'PurchaseNotFoundError';
  }
}

export class PointsAlreadySpentError extends Error {
  constructor() {
    super(
      'Ya usaste los puntos de esta compra, así que no se puede reembolsar.',
    );
    this.name = 'PointsAlreadySpentError';
  }
}

export class RefundWindowExpiredError extends Error {
  constructor() {
    super('Pasaron más de 7 días desde la compra: ya no se puede reembolsar.');
    this.name = 'RefundWindowExpiredError';
  }
}

/** El backend sigue mandando `refundableUntil` vencido: la vigencia la decide la hora local. */
export function isRefundable(
  movement: PointsMovement,
  now: Date = new Date(),
): boolean {
  return (
    movement.purchaseId !== null &&
    movement.refundableUntil !== null &&
    new Date(movement.refundableUntil).getTime() > now.getTime()
  );
}

export function formatPrice(priceCents: number, currency: string): string {
  return new Intl.NumberFormat('es-AR', {style: 'currency', currency}).format(
    priceCents / 100,
  );
}

export function formatPoints(points: number): string {
  return `${new Intl.NumberFormat('es-AR').format(points)} puntos`;
}

const REASONS: Record<string, string> = {
  purchase: 'Compra de puntos',
  refund: 'Reembolso de compra',
  refund_reverted: 'Reembolso rechazado: puntos devueltos',
};

export function describeMovement(reason: string): string {
  return REASONS[reason] ?? 'Movimiento de puntos';
}
