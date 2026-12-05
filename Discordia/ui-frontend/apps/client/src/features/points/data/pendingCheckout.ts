import type {PendingCheckoutStore} from '../model/PointsModel';

// En Android/iOS el checkout se abre sobre la app, que sigue viva: alcanza con memoria para que la
// compra sobreviva a salir y volver a entrar a la pantalla.
let pendingPurchaseId: string | null = null;

export const pendingCheckout: PendingCheckoutStore = {
  remember(purchaseId) {
    pendingPurchaseId = purchaseId;
  },
  recall() {
    return pendingPurchaseId;
  },
  forget() {
    pendingPurchaseId = null;
  },
};
