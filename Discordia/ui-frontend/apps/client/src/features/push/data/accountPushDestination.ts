import type {PushDestination} from './AccountPushRepository';

export type DestinationResult =
  PushDestination | 'prompt' | 'denied' | 'dismissed';
/**
 * `replace`: descarta la credencial física y el id guardados para crear otros. Se usa cuando NS
 * rechaza el destino porque esa credencial ya figura en otro registro (p. ej. de un gateway anterior).
 * Las plataformas que no pueden renovarla lo ignoran.
 */
export type ReadPushDestination = (
  signal: AbortSignal,
  enable: boolean,
  replace?: boolean,
) => Promise<DestinationResult>;

export function subscribeToDestinationChanges(_sync: () => void) {
  return () => {};
}

export function useAccountPushDestination(): ReadPushDestination | null {
  return null;
}
