import {useEffect, useRef} from 'react';

/**
 * Hook que gestiona el foco compartido entre un input y un emoji picker.
 *
 * El foco puede moverse entre el input y el buscador de emojis sin cerrar
 * la edición: solo se cierra cuando el foco sale del campo por completo.
 * El timer difiere la decisión un turno para dejar que el otro foco se
 * registre primero.
 */
export function useInlineEditFocus(onBlur: () => void) {
  const focusedWithinRef = useRef(false);
  const pickerOpenRef = useRef(false);
  const mountedRef = useRef(true);
  const blurTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const onBlurRef = useRef(onBlur);

  useEffect(() => {
    onBlurRef.current = onBlur;
  }, [onBlur]);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
      if (blurTimer.current) clearTimeout(blurTimer.current);
    };
  }, []);

  const cancelPendingBlur = () => {
    if (blurTimer.current) {
      clearTimeout(blurTimer.current);
      blurTimer.current = null;
    }
  };

  const scheduleBlurCheck = () => {
    if (!mountedRef.current) return;
    if (blurTimer.current) clearTimeout(blurTimer.current);
    // No poner focusedWithinRef.current = false aquí: se hará dentro del timeout
    // para dar tiempo al usuario a reenfocar el campo antes de cancelar la edición.
    blurTimer.current = setTimeout(() => {
      blurTimer.current = null;
      if (!mountedRef.current) return;
      focusedWithinRef.current = false;
      if (!focusedWithinRef.current && !pickerOpenRef.current) {
        onBlurRef.current();
      }
    }, 0);
  };

  const handleInputFocus = () => {
    focusedWithinRef.current = true;
    cancelPendingBlur();
  };

  const handleInputBlur = () => {
    scheduleBlurCheck();
  };

  const handlePickerOpenChange = (open: boolean) => {
    pickerOpenRef.current = open;
    if (open) {
      focusedWithinRef.current = true;
      cancelPendingBlur();
    } else {
      focusedWithinRef.current = false;
      scheduleBlurCheck();
    }
  };

  const handleSearchFocus = () => {
    focusedWithinRef.current = true;
    cancelPendingBlur();
  };

  const handleSearchBlur = () => {
    focusedWithinRef.current = false;
    scheduleBlurCheck();
  };

  return {
    handleInputFocus,
    handleInputBlur,
    handlePickerOpenChange,
    handleSearchFocus,
    handleSearchBlur,
  };
}
