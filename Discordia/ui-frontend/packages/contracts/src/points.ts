/** Contratos de payments-service (`/api/v1/points/**`). */

export type PointPackageResponse = {
  id: string;
  points: number;
  /** Precio en centavos de `currency`; lo define el backend. */
  priceCents: number;
  currency: string;
};

export type PointPackageListResponse = {
  items: PointPackageResponse[];
};

export type PointsBalanceResponse = {
  balance: number;
};

export type PointsLedgerEntryResponse = {
  id: string;
  /** Positivo acredita, negativo debita. */
  points: number;
  reason: string;
  packageId: string | null;
  createdAt: string;
  purchaseId: string | null;
  /**
   * Solo en la acreditación de una compra aprobada: hasta cuándo se puede pedir su reembolso
   * (7 días desde la compra). Pasada esa fecha sigue viniendo; el cliente la compara con la hora.
   */
  refundableUntil: string | null;
};

export type PointsHistoryResponse = {
  items: PointsLedgerEntryResponse[];
};

/** Adónde vuelve el usuario al terminar el checkout: la web o la app mobile. */
export type CheckoutReturn = 'web' | 'app';

export type CreatePurchaseRequest = {
  packageId: string;
  /** `app`: Mercado Pago vuelve a una página que reabre la app. Por defecto, `web`. */
  returnTo?: CheckoutReturn;
};

/**
 * `approved`: puntos acreditados. `rejected`: el pago fue rechazado y no se acreditó nada.
 * `refund_pending`: se pidió el reembolso, los puntos ya se descontaron y falta que Mercado Pago
 * confirme la devolución. `refunded`: se devolvió la plata.
 */
export type PurchaseStatus =
  'pending' | 'approved' | 'rejected' | 'refund_pending' | 'refunded';

export type PurchaseResponse = {
  id: string;
  packageId: string;
  points: number;
  priceCents: number;
  currency: string;
  status: PurchaseStatus;
  checkoutUrl: string | null;
  createdAt: string;
};

/** 409 al pedir un reembolso cuando el usuario ya no tiene los puntos de la compra. */
export const POINTS_ALREADY_SPENT_TYPE =
  'https://discordia.local/problems/points_already_spent';
/** 409 al pedir un reembolso pasados los 7 días de la compra. */
export const REFUND_WINDOW_EXPIRED_TYPE =
  'https://discordia.local/problems/refund_window_expired';
