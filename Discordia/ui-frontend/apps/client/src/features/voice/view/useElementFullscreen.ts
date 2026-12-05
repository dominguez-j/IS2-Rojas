import {useCallback, useEffect, useState, type RefObject} from 'react';
import type {View} from 'react-native';

export type ElementFullscreen = {
  supported: boolean;
  active: boolean;
  toggle: () => void;
};

/**
 * Pantalla completa de un elemento con la Fullscreen API. En React Native Web la
 * referencia de un `View` es el elemento del DOM. El navegador lo estira a toda
 * la pantalla aunque tenga un ancho fijo.
 */
export function useElementFullscreen(
  target: RefObject<View | null>,
): ElementFullscreen {
  const supported =
    typeof document !== 'undefined' && document.fullscreenEnabled === true;
  const [active, setActive] = useState(false);

  useEffect(() => {
    if (!supported) return;
    const sync = () =>
      setActive(
        document.fullscreenElement !== null &&
          document.fullscreenElement === (target.current as unknown),
      );
    document.addEventListener('fullscreenchange', sync);
    return () => document.removeEventListener('fullscreenchange', sync);
  }, [supported, target]);

  const toggle = useCallback(() => {
    if (!supported) return;
    if (document.fullscreenElement) {
      void document.exitFullscreen().catch(() => undefined);
      return;
    }
    const element = target.current as unknown as HTMLElement | null;
    void element?.requestFullscreen?.().catch(() => undefined);
  }, [supported, target]);

  return {supported, active, toggle};
}
