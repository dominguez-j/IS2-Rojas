import {useCallback, useRef, useState} from 'react';
import type {
  LayoutChangeEvent,
  NativeScrollEvent,
  NativeSyntheticEvent,
  TextInputContentSizeChangeEventData,
  TextInputScrollEvent,
} from 'react-native';

type WebScrollableElement = {
  scrollTop: number;
  scrollHeight?: number;
  clientHeight?: number;
};

/**
 * Métricas para dibujar un indicador de scroll propio, transversal a
 * web + mobile. Se conecta a `onScroll`/`onLayout` de cualquier vista con
 * scroll (ScrollView o TextInput multilínea).
 */
export function useScrollIndicator() {
  const [trackHeight, setTrackHeight] = useState(0);
  const [contentHeight, setContentHeight] = useState(0);
  const [scrollY, setScrollY] = useState(0);
  const [viewportHeight, setViewportHeight] = useState<number | null>(null);
  // Nodo del textarea en web (para aplicar arrastre del thumb). En native
  // siempre es null: ahí se arrastra el contenido directamente.
  const textNodeRef = useRef<WebScrollableElement | null>(null);

  const onLayout = useCallback((event: LayoutChangeEvent) => {
    setTrackHeight(event.nativeEvent.layout.height);
  }, []);

  const onViewportLayout = useCallback((event: LayoutChangeEvent) => {
    setViewportHeight(event.nativeEvent.layout.height);
  }, []);

  const onContentSizeChange = useCallback((_width: number, height: number) => {
    setContentHeight(height);
  }, []);

  const onScroll = useCallback(
    (event: NativeSyntheticEvent<NativeScrollEvent>) => {
      const {contentOffset, contentSize, layoutMeasurement} = event.nativeEvent;
      setContentHeight(contentSize.height);
      setScrollY(contentOffset.y);
      setViewportHeight(layoutMeasurement.height);
    },
    [],
  );

  const onTextContentSize = useCallback(
    (event: NativeSyntheticEvent<TextInputContentSizeChangeEventData>) => {
      setContentHeight(event.nativeEvent.contentSize.height);
    },
    [],
  );

  const onTextScroll = useCallback((event: TextInputScrollEvent) => {
    const nativeEvent = event.nativeEvent as unknown as {
      contentOffset?: {y?: number};
    } | null;
    const y = nativeEvent?.contentOffset?.y;
    if (typeof y === 'number') {
      // Forma de RN (native): el evento ya trae el offset normalizado.
      setScrollY(y);
      return;
    }
    // Web (RNW): el evento es del DOM, se mide el textarea directamente.
    const target = (event as unknown as {target?: unknown}).target as
      WebScrollableElement | null | undefined;
    if (target && typeof target.scrollTop === 'number') {
      textNodeRef.current = target;
      setScrollY(target.scrollTop);
      if (typeof target.scrollHeight === 'number') {
        setContentHeight(target.scrollHeight);
      }
      if (typeof target.clientHeight === 'number') {
        setViewportHeight(target.clientHeight);
      }
    }
  }, []);

  const scrollTextTo = useCallback((y: number) => {
    const node = textNodeRef.current;
    if (node) node.scrollTop = y;
  }, []);

  // En inputs la ventana visible coincide con la pista del indicador.
  const viewport = viewportHeight ?? trackHeight;
  const maxOffset = contentHeight - viewport;
  const scrollable =
    contentHeight > 0 && viewport > 0 && contentHeight > viewport;

  return {
    trackHeight,
    thumbFraction: scrollable ? viewport / contentHeight : 1,
    thumbOffset: scrollable && maxOffset > 0 ? scrollY / maxOffset : 0,
    scrollable,
    onLayout,
    onViewportLayout,
    onContentSizeChange,
    onScroll,
    onTextContentSize,
    onTextScroll,
    scrollTextTo,
  };
}

export type ScrollIndicatorMetrics = {
  trackHeight: number;
  thumbFraction: number;
  thumbOffset: number;
};
