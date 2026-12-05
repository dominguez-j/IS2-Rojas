import type {PendingCheckoutStore} from '../model/PointsModel';

// En web el checkout reemplaza la pestaña y el usuario puede volver en otra (escribiendo la URL o
// desde un acceso directo), así que la compra se guarda en `localStorage`, compartido entre
// pestañas. No queda colgada: se borra al resolverse y una compra ajena el backend la responde con
// 404. Si el navegador bloquea el almacenamiento, solo se pierde el aviso; los puntos los acredita
// igual el backend.
const STORAGE_KEY = 'discordia.points.pendingPurchaseId';

export const pendingCheckout: PendingCheckoutStore = {
  remember(purchaseId) {
    try {
      globalThis.localStorage?.setItem(STORAGE_KEY, purchaseId);
    } catch {
      // Sin almacenamiento disponible.
    }
  },
  recall() {
    try {
      return globalThis.localStorage?.getItem(STORAGE_KEY) ?? null;
    } catch {
      return null;
    }
  },
  forget() {
    try {
      globalThis.localStorage?.removeItem(STORAGE_KEY);
    } catch {
      // Sin almacenamiento disponible.
    }
  },
};
