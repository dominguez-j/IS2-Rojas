import type {RefObject} from 'react';
import type {View} from 'react-native';

import type {ElementFullscreen} from './useElementFullscreen';

/**
 * En Android/iOS no hay pantalla completa de un elemento: el video ya ocupa el
 * escenario y el botón no se muestra.
 */
export function useElementFullscreen(
  _target: RefObject<View | null>,
): ElementFullscreen {
  return {supported: false, active: false, toggle: () => undefined};
}
