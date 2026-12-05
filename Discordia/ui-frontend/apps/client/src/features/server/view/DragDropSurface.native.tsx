import {useEffect, useRef} from 'react';
import {StyleSheet, View} from 'react-native';
import {Gesture, GestureDetector} from 'react-native-gesture-handler';
import {colors, spacing} from '@discordia/design-system';

import {isSameChannelDragItem} from '../model/ChannelDropTargets';
import type {DragDropSurfaceProps} from './DragDropSurface';
import {
  CHANNEL_DRAG_LONG_PRESS_MS,
  useChannelDrag,
} from './ChannelDragProvider';

/**
 * Variante native del drag & drop: mantener apretado ~400 ms levanta el canal
 * o la categoría y, sin soltar, se arrastra hasta otra posición o categoría.
 * Usa `activateAfterLongPress` de Pan para no depender de un LongPress aparte:
 * así el mismo gesto se mantiene activo mientras dura el desplazamiento.
 */
export function DragDropSurface({
  children,
  enabled,
  dragItem,
  dropTarget,
  accepts,
  dropIndicatorInset = spacing.md,
  onDrop,
}: DragDropSurfaceProps) {
  const drag = useChannelDrag();
  const registerDropTarget = drag?.registerDropTarget;
  const surfaceRef = useRef<View>(null);

  useEffect(() => {
    if (!enabled || !dropTarget || !registerDropTarget) return;

    return registerDropTarget({
      key: dropTarget,
      accepts,
      ref: surfaceRef,
      onDrop,
    });
  }, [
    accepts,
    dropIndicatorInset,
    dropTarget,
    enabled,
    onDrop,
    registerDropTarget,
  ]);

  if (!enabled || (!dragItem && !dropTarget)) return <>{children}</>;

  const isDragged = isSameChannelDragItem(dragItem, drag?.activeItem);
  const isDropTarget = isSameChannelDragItem(dropTarget, drag?.dropTargetKey);
  const gesture = Gesture.Pan()
    .activateAfterLongPress(CHANNEL_DRAG_LONG_PRESS_MS)
    .runOnJS(true)
    // react-hooks/refs no puede saber que los callbacks de Gesture corren en un
    // toque y no durante el render; leer la ref ahí es seguro.
    // eslint-disable-next-line react-hooks/refs
    .onStart(event => {
      const source = surfaceRef.current;
      if (!dragItem || !source) return;
      drag?.beginDrag(dragItem, event.absoluteY, {
        preview: children,
        source,
      });
    })
    .onUpdate(event => {
      drag?.updateDrag(event.absoluteY, event.translationY);
    })
    .onFinalize(() => {
      drag?.endDrag();
    });

  const surface = (
    <View
      ref={surfaceRef}
      collapsable={false}
      style={[styles.surface, isDragged ? styles.source : null]}>
      {children}
      {isDropTarget && !isDragged ? (
        <View
          pointerEvents="none"
          style={[
            styles.indicator,
            drag?.dropPosition === 'before'
              ? styles.indicatorBefore
              : styles.indicatorAfter,
            {left: -dropIndicatorInset, right: -dropIndicatorInset},
          ]}
        />
      ) : null}
    </View>
  );

  if (!dragItem) return surface;

  return <GestureDetector gesture={gesture}>{surface}</GestureDetector>;
}

const styles = StyleSheet.create({
  surface: {
    position: 'relative',
    width: '100%',
  },
  // La fila arrastrada no se mueve: el preview flotante sigue al dedo mientras
  // el origen queda atenuado como referencia de dónde salió.
  source: {
    opacity: 0.35,
  },
  indicator: {
    position: 'absolute',
    height: 2,
    borderRadius: 1,
    backgroundColor: colors.accent,
  },
  indicatorBefore: {
    top: 0,
  },
  indicatorAfter: {
    bottom: 0,
  },
});
