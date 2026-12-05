import {useState, type DragEvent, type KeyboardEvent} from 'react';

import {colors, spacing} from '@discordia/design-system';

import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from '../model/ChannelLayout';
import {DEFAULT_CHANNEL_CATEGORY_ID} from '../model/ChannelLayout';
import {isSameChannelDragItem} from '../model/ChannelDropTargets';
import type {DragDropSurfaceProps} from './DragDropSurface';

const DRAG_DATA_TYPES = {
  channel: 'application/x-discordia-channel',
  category: 'application/x-discordia-category',
  role: 'application/x-discordia-role',
} as const;

let activeDragItem: ChannelLayoutDragItem | null = null;

function parseDragItem(value: string): ChannelLayoutDragItem | null {
  try {
    const item: unknown = JSON.parse(value);
    if (
      item &&
      typeof item === 'object' &&
      'type' in item &&
      (item.type === 'channel' ||
        item.type === 'category' ||
        item.type === 'role') &&
      'id' in item &&
      typeof item.id === 'string'
    ) {
      return {type: item.type, id: item.id};
    }
  } catch {
    return null;
  }
  return null;
}

export function DragDropSurface({
  children,
  enabled,
  dragItem,
  dropTarget,
  accepts,
  dropIndicatorInset = spacing.md,
  dragLabel,
  onDrop,
  onKeyboardMove,
}: DragDropSurfaceProps) {
  const [dropPosition, setDropPosition] = useState<CategoryDropPosition | null>(
    null,
  );

  if (!enabled || (!dragItem && !dropTarget)) return children;

  const acceptsItemType = (itemType: ChannelLayoutDragItem['type']) =>
    !accepts ||
    (Array.isArray(accepts)
      ? accepts.includes(itemType)
      : accepts === itemType);

  const dragItemType = (event: DragEvent<HTMLDivElement>) =>
    (Object.keys(DRAG_DATA_TYPES) as ChannelLayoutDragItem['type'][]).find(
      type => event.dataTransfer.types.includes(DRAG_DATA_TYPES[type]),
    );

  const positionForEvent = (
    event: DragEvent<HTMLDivElement>,
    itemType: ChannelLayoutDragItem['type'] | undefined,
  ): CategoryDropPosition => {
    if (dropTarget?.type === 'category' && itemType === 'channel') {
      return dropTarget.id === DEFAULT_CHANNEL_CATEGORY_ID ? 'before' : 'after';
    }
    const bounds = event.currentTarget.getBoundingClientRect();
    return event.clientY >= bounds.top + bounds.height / 2 ? 'after' : 'before';
  };

  const setDropIndicator = (position: CategoryDropPosition | null) => {
    setDropPosition(position);
  };

  const handleDragStart = (event: DragEvent<HTMLDivElement>) => {
    if (!dragItem) return;
    activeDragItem = dragItem;
    event.stopPropagation();
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData(
      DRAG_DATA_TYPES[dragItem.type],
      JSON.stringify(dragItem),
    );
  };
  const handleDragOver = (event: DragEvent<HTMLDivElement>) => {
    if (!dropTarget) return;
    const itemType = dragItemType(event);
    if (!itemType || !acceptsItemType(itemType)) return;
    if (isSameChannelDragItem(activeDragItem, dropTarget)) {
      setDropIndicator(null);
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    event.dataTransfer.dropEffect = 'move';
    setDropIndicator(positionForEvent(event, itemType));
  };

  const handleDrop = (event: DragEvent<HTMLDivElement>) => {
    if (!dropTarget || !onDrop) return;
    const item = parseDragItem(
      event.dataTransfer.getData(DRAG_DATA_TYPES.channel) ||
        event.dataTransfer.getData(DRAG_DATA_TYPES.category) ||
        event.dataTransfer.getData(DRAG_DATA_TYPES.role),
    );
    if (
      !item ||
      !acceptsItemType(item.type) ||
      isSameChannelDragItem(item, dropTarget)
    ) {
      return;
    }

    event.preventDefault();
    event.stopPropagation();
    setDropIndicator(null);
    onDrop(item, dropTarget, positionForEvent(event, item.type));
  };

  const handleDragLeave = (event: DragEvent<HTMLDivElement>) => {
    if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
      setDropIndicator(null);
    }
  };

  const handleKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (!dragItem || !onKeyboardMove) return;
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
    event.preventDefault();
    onKeyboardMove(dragItem, event.key === 'ArrowUp' ? -1 : 1);
  };

  return (
    <div
      draggable={Boolean(dragItem)}
      role="group"
      tabIndex={dragItem ? 0 : undefined}
      aria-label={dragLabel}
      aria-roledescription={dragItem ? 'Elemento movible' : undefined}
      onDragStart={handleDragStart}
      onDragEnd={() => {
        activeDragItem = null;
        setDropPosition(null);
      }}
      onDragEnter={event => {
        const itemType = dragItemType(event);
        const isSelfDrop = isSameChannelDragItem(activeDragItem, dropTarget);
        if (
          dropTarget &&
          itemType &&
          acceptsItemType(itemType) &&
          !isSelfDrop
        ) {
          event.stopPropagation();
          setDropIndicator(positionForEvent(event, itemType));
        } else if (isSelfDrop) {
          setDropIndicator(null);
        }
      }}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
      onKeyDown={handleKeyDown}
      style={{
        display: 'block',
        position: 'relative',
        width: '100%',
        cursor: dragItem ? 'grab' : undefined,
      }}>
      {children}
      {dropPosition ? (
        <div
          aria-hidden="true"
          style={{
            position: 'absolute',
            right: -dropIndicatorInset,
            [dropPosition === 'before' ? 'top' : 'bottom']: 0,
            left: -dropIndicatorInset,
            width: `calc(100% + ${dropIndicatorInset * 2}px)`,
            height: 2,
            backgroundColor: colors.accent,
            pointerEvents: 'none',
          }}
        />
      ) : null}
    </div>
  );
}
