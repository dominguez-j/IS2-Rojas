import type {CheckoutReturn} from '@discordia/contracts';

export const CHECKOUT_RETURN_TO: CheckoutReturn = 'web';

// En web se navega en la misma pestaña: un `window.open` después del POST lo bloquean los
// navegadores por no venir directo del clic. Mercado Pago vuelve a `/points?external_reference=…`.
export async function openCheckout(url: string): Promise<void> {
  window.location.assign(url);
}
