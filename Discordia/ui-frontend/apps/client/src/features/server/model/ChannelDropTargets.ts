import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from './ChannelLayout';
import {DEFAULT_CHANNEL_CATEGORY_ID} from './ChannelLayout';

/**
 * Geometría de un drop target en coordenadas del contenido del scroll (no de
 * pantalla), para que el auto-scroll no invalide las posiciones medidas al
 * empezar el arrastre. `top` es el borde superior del target.
 */
export type ChannelDropTargetRect = {
  key: ChannelLayoutDragItem;
  accepts?: ChannelLayoutDragItem['type'] | ChannelLayoutDragItem['type'][];
  top: number;
  height: number;
};

export type ChannelDropResolution = {
  target: ChannelLayoutDragItem;
  position: CategoryDropPosition;
};

export function channelDragItemKey(item: ChannelLayoutDragItem): string {
  return `${item.type}:${item.id}`;
}

export function isSameChannelDragItem(
  a: ChannelLayoutDragItem | null | undefined,
  b: ChannelLayoutDragItem | null | undefined,
): boolean {
  return Boolean(a && b && a.type === b.type && a.id === b.id);
}

export function acceptsChannelDragItem(
  target: ChannelDropTargetRect,
  itemType: ChannelLayoutDragItem['type'],
): boolean {
  if (!target.accepts) return true;
  return Array.isArray(target.accepts)
    ? target.accepts.includes(itemType)
    : target.accepts === itemType;
}

/**
 * Espeja la posición que calcula la variante web con el evento de drag:
 * soltar un canal sobre una categoría lo manda al final (después del header)
 * salvo en "Sin categoría", que se inserta al principio. Sobre un canal o
 * entre categorías, decide el punto medio del target.
 */
function positionForTarget(
  target: ChannelDropTargetRect,
  pointerY: number,
  activeItem: ChannelLayoutDragItem,
): CategoryDropPosition {
  if (target.key.type === 'category' && activeItem.type === 'channel') {
    return target.key.id === DEFAULT_CHANNEL_CATEGORY_ID ? 'before' : 'after';
  }
  return pointerY >= target.top + target.height / 2 ? 'after' : 'before';
}

/**
 * Elige el target más específico que contiene al puntero: un canal gana sobre
 * la categoría que lo envuelve, y entre iguales gana el rectángulo más chico.
 */
export function resolveChannelDropTarget(
  pointerY: number,
  targets: ChannelDropTargetRect[],
  activeItem: ChannelLayoutDragItem,
): ChannelDropResolution | null {
  const containing = targets.filter(
    target =>
      !isSameChannelDragItem(target.key, activeItem) &&
      acceptsChannelDragItem(target, activeItem.type) &&
      pointerY >= target.top &&
      pointerY <= target.top + target.height,
  );

  const target = [...containing].sort((a, b) => {
    if (a.key.type !== b.key.type) return a.key.type === 'channel' ? -1 : 1;
    return a.height - b.height;
  })[0];

  if (!target) return null;

  return {
    target: target.key,
    position: positionForTarget(target, pointerY, activeItem),
  };
}
