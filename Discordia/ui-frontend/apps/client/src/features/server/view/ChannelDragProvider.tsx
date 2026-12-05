import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
  type RefObject,
} from 'react';
import type {ScrollView, View} from 'react-native';
import {useSharedValue, type SharedValue} from 'react-native-reanimated';

import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from '../model/ChannelLayout';
import type {
  ChannelDropResolution,
  ChannelDropTargetRect,
} from '../model/ChannelDropTargets';
import {
  channelDragItemKey,
  isSameChannelDragItem,
  resolveChannelDropTarget,
} from '../model/ChannelDropTargets';

/** Tiempo que hay que mantener apretado antes de que arranque el arrastre. */
export const CHANNEL_DRAG_LONG_PRESS_MS = 400;
/** Distancia al borde del viewport que dispara el auto-scroll. */
const AUTO_SCROLL_EDGE = 56;
/** Píxeles que se desplaza por tick (16 ms ≈ 60 fps). */
const AUTO_SCROLL_STEP = 10;
const AUTO_SCROLL_INTERVAL = 16;
/**
 * Movimiento mínimo para considerar que hubo arrastre: si el usuario mantiene
 * apretado y suelta sin moverse, el long-press no debe reordenar nada.
 */
const DRAG_SLOP = 8;

export type ChannelDropTargetRegistration = {
  key: ChannelLayoutDragItem;
  accepts?: ChannelLayoutDragItem['type'] | ChannelLayoutDragItem['type'][];
  ref: RefObject<View | null>;
  onDrop?: (
    item: ChannelLayoutDragItem,
    target: ChannelLayoutDragItem,
    position: CategoryDropPosition,
  ) => void;
};

export type ChannelFloatingPreview = {
  /** Borde superior del origen, relativo a la columna del sidebar. */
  top: number;
  content: ReactNode;
};

export type ChannelDragContextValue = {
  activeItem: ChannelLayoutDragItem | null;
  dragging: boolean;
  dropTargetKey: ChannelLayoutDragItem | null;
  dropPosition: CategoryDropPosition | null;
  floating: ChannelFloatingPreview | null;
  /** Desplazamiento vertical del preview flotante respecto del origen. */
  translation: SharedValue<number>;
  registerDropTarget: (
    registration: ChannelDropTargetRegistration,
  ) => () => void;
  beginDrag: (
    item: ChannelLayoutDragItem,
    absoluteY: number,
    options: {preview: ReactNode; source: View},
  ) => void;
  updateDrag: (absoluteY: number, translationY: number) => void;
  endDrag: () => void;
};

const ChannelDragContext = createContext<ChannelDragContextValue | null>(null);

export function useChannelDrag(): ChannelDragContextValue | null {
  return useContext(ChannelDragContext);
}

type ChannelDragProviderProps = {
  children: ReactNode;
  /** Scroll del sidebar: destino del auto-scroll. */
  scrollRef: RefObject<ScrollView | null>;
  /** Viewport visible del scroll: origen de las mediciones de pantalla. */
  viewportRef: RefObject<View | null>;
  /** Columna del sidebar: sistema de coordenadas del preview flotante. */
  containerRef: RefObject<View | null>;
  contentOffsetRef: RefObject<number>;
  contentHeightRef: RefObject<number>;
  onDraggingChange?: (dragging: boolean) => void;
};

function isSameResolution(
  a: ChannelDropResolution | null,
  b: ChannelDropResolution | null,
): boolean {
  if (a === b) return true;
  if (!a || !b) return false;
  return a.position === b.position && isSameChannelDragItem(a.target, b.target);
}

/**
 * Coordina el arrastre nativo de canales y categorías: registra los drop
 * targets, mide sus posiciones en coordenadas del contenido (una sola vez al
 * empezar, así el auto-scroll no las invalida), resuelve el destino bajo el
 * dedo y ejecuta el `onDrop` del target elegido. La fila origen se atenúa y el
 * preview flotante lo dibuja `ChannelSidebar` dentro de su columna.
 */
export function ChannelDragProvider({
  children,
  scrollRef,
  viewportRef,
  containerRef,
  contentOffsetRef,
  contentHeightRef,
  onDraggingChange,
}: ChannelDragProviderProps) {
  const [activeItem, setActiveItem] = useState<ChannelLayoutDragItem | null>(
    null,
  );
  const [resolution, setResolution] = useState<ChannelDropResolution | null>(
    null,
  );
  const [floating, setFloating] = useState<ChannelFloatingPreview | null>(null);
  const translation = useSharedValue(0);

  const registry = useRef(new Map<string, ChannelDropTargetRegistration>());
  const measuredRects = useRef(new Map<string, ChannelDropTargetRect>());
  const viewport = useRef({top: 0, height: 0});
  const pointerY = useRef(0);
  const startY = useRef(0);
  const scrollOffset = useRef(0);
  const activeItemRef = useRef<ChannelLayoutDragItem | null>(null);
  const resolutionRef = useRef<ChannelDropResolution | null>(null);
  const autoScroll = useRef<{
    direction: 1 | -1;
    timer: ReturnType<typeof setInterval>;
  } | null>(null);
  const onDraggingChangeRef = useRef(onDraggingChange);
  useEffect(() => {
    onDraggingChangeRef.current = onDraggingChange;
  }, [onDraggingChange]);

  const registerDropTarget = useCallback(
    (registration: ChannelDropTargetRegistration) => {
      const key = channelDragItemKey(registration.key);
      registry.current.set(key, registration);
      return () => {
        if (registry.current.get(key) === registration) {
          registry.current.delete(key);
        }
      };
    },
    [],
  );

  const stopAutoScroll = useCallback(() => {
    if (autoScroll.current) {
      clearInterval(autoScroll.current.timer);
      autoScroll.current = null;
    }
  }, []);

  const resolveForPointer = useCallback(() => {
    const item = activeItemRef.current;
    if (!item) return;

    const targets: ChannelDropTargetRect[] = [];
    registry.current.forEach((registration, key) => {
      const rect = measuredRects.current.get(key);
      if (rect) targets.push(rect);
    });

    const next = resolveChannelDropTarget(
      pointerY.current - viewport.current.top + scrollOffset.current,
      targets,
      item,
    );
    if (isSameResolution(resolutionRef.current, next)) return;

    resolutionRef.current = next;
    setResolution(next);
  }, []);

  const startAutoScroll = useCallback(
    (direction: 1 | -1) => {
      if (autoScroll.current?.direction === direction) return;

      stopAutoScroll();
      autoScroll.current = {
        direction,
        timer: setInterval(() => {
          const maxOffset = Math.max(
            0,
            contentHeightRef.current - viewport.current.height,
          );
          const next = Math.min(
            maxOffset,
            Math.max(0, scrollOffset.current + direction * AUTO_SCROLL_STEP),
          );

          if (next === scrollOffset.current) {
            stopAutoScroll();
            return;
          }

          scrollOffset.current = next;
          scrollRef.current?.scrollTo({y: next, animated: false});
          resolveForPointer();
        }, AUTO_SCROLL_INTERVAL),
      };
    },
    [contentHeightRef, resolveForPointer, scrollRef, stopAutoScroll],
  );

  const updateAutoScroll = useCallback(
    (absoluteY: number) => {
      const {top, height} = viewport.current;
      if (!height) return;

      const maxOffset = Math.max(0, contentHeightRef.current - height);
      const topDistance = absoluteY - top;
      const bottomDistance = top + height - absoluteY;
      let direction: 1 | -1 | null = null;

      if (topDistance < AUTO_SCROLL_EDGE && scrollOffset.current > 0) {
        direction = -1;
      } else if (
        bottomDistance < AUTO_SCROLL_EDGE &&
        scrollOffset.current < maxOffset
      ) {
        direction = 1;
      }

      if (direction === null) {
        stopAutoScroll();
        return;
      }
      startAutoScroll(direction);
    },
    [contentHeightRef, startAutoScroll, stopAutoScroll],
  );

  const beginDrag = useCallback(
    (
      item: ChannelLayoutDragItem,
      absoluteY: number,
      options: {preview: ReactNode; source: View},
    ) => {
      if (activeItemRef.current) return;

      activeItemRef.current = item;
      pointerY.current = absoluteY;
      startY.current = absoluteY;
      scrollOffset.current = contentOffsetRef.current;
      measuredRects.current = new Map();
      resolutionRef.current = null;
      setActiveItem(item);
      setResolution(null);
      setFloating(null);
      // react-hooks/immutability no reconoce las SharedValue de Reanimated:
      // asignar `.value` es su API pública, no una mutación de estado de React.
      // eslint-disable-next-line react-hooks/immutability
      translation.value = 0;
      onDraggingChangeRef.current?.(true);

      containerRef.current?.measureInWindow((cx, cy) => {
        if (activeItemRef.current !== item) return;
        options.source.measureInWindow((_sx, sy) => {
          if (activeItemRef.current !== item) return;
          setFloating({
            top: sy - cy,
            content: options.preview,
          });
        });
      });

      viewportRef.current?.measureInWindow((_x, y, _width, height) => {
        // El drag pudo terminar antes de que llegue la medición.
        if (activeItemRef.current !== item) return;

        viewport.current = {top: y, height};
        const registrations = [...registry.current.entries()].filter(
          ([, registration]) => registration.ref.current,
        );
        if (registrations.length === 0) {
          resolveForPointer();
          return;
        }

        const offset = scrollOffset.current;
        let pending = registrations.length;
        registrations.forEach(([key, registration]) => {
          registration.ref.current?.measureInWindow((_rx, ry, _rw, rh) => {
            measuredRects.current.set(key, {
              key: registration.key,
              accepts: registration.accepts,
              top: ry - y + offset,
              height: rh,
            });
            pending -= 1;
            if (pending === 0) resolveForPointer();
          });
        });
      });
    },
    [
      containerRef,
      contentOffsetRef,
      resolveForPointer,
      translation,
      viewportRef,
      // viewportRef se usa en beginDrag; el resto de las deps son estables.
    ],
  );

  const updateDrag = useCallback(
    (absoluteY: number, translationY: number) => {
      if (!activeItemRef.current) return;

      pointerY.current = absoluteY;
      // eslint-disable-next-line react-hooks/immutability
      translation.value = translationY;
      resolveForPointer();
      updateAutoScroll(absoluteY);
    },
    [resolveForPointer, translation, updateAutoScroll],
  );

  const endDrag = useCallback(() => {
    const item = activeItemRef.current;
    if (!item) return;

    stopAutoScroll();
    const finalResolution = resolutionRef.current;
    const moved = Math.abs(pointerY.current - startY.current) >= DRAG_SLOP;

    activeItemRef.current = null;
    resolutionRef.current = null;
    measuredRects.current = new Map();
    setActiveItem(null);
    setResolution(null);
    setFloating(null);
    // eslint-disable-next-line react-hooks/immutability
    translation.value = 0;
    onDraggingChangeRef.current?.(false);

    if (!finalResolution || !moved) return;

    const registration = registry.current.get(
      channelDragItemKey(finalResolution.target),
    );
    registration?.onDrop?.(
      item,
      finalResolution.target,
      finalResolution.position,
    );
  }, [stopAutoScroll, translation]);

  useEffect(
    () => () => {
      stopAutoScroll();
      onDraggingChangeRef.current?.(false);
    },
    [stopAutoScroll],
  );

  const dragging = activeItem !== null;
  const value = useMemo<ChannelDragContextValue>(
    () => ({
      activeItem,
      dragging,
      dropTargetKey: resolution?.target ?? null,
      dropPosition: resolution?.position ?? null,
      floating,
      translation,
      registerDropTarget,
      beginDrag,
      updateDrag,
      endDrag,
    }),
    [
      activeItem,
      beginDrag,
      dragging,
      endDrag,
      floating,
      registerDropTarget,
      resolution,
      translation,
      updateDrag,
    ],
  );

  return (
    <ChannelDragContext.Provider value={value}>
      {children}
    </ChannelDragContext.Provider>
  );
}
