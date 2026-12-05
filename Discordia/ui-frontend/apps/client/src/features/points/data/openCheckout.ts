import * as Linking from 'expo-linking';
import * as WebBrowser from 'expo-web-browser';

import type {CheckoutReturn} from '@discordia/contracts';

/** En Android/iOS, Mercado Pago vuelve a una página web que reabre la app (`/checkout-return`). */
export const CHECKOUT_RETURN_TO: CheckoutReturn = 'app';

// El checkout se abre en una sesión del navegador del sistema que se cierra sola cuando la página
// de vuelta abre `discordia://points`: el usuario termina en la app y no en el navegador. La
// promesa resuelve al volver (o al cerrar el navegador); la espera del pago la maneja
// `usePointsViewModel` con la app en primer plano.
export async function openCheckout(url: string): Promise<void> {
  await WebBrowser.openAuthSessionAsync(url, Linking.createURL('points'));
}
