import type {ReactNode} from 'react';

import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from '../model/ChannelLayout';

export type DragDropSurfaceProps = {
  children: ReactNode;
  enabled: boolean;
  dragItem?: ChannelLayoutDragItem;
  dropTarget?: ChannelLayoutDragItem;
  accepts?: ChannelLayoutDragItem['type'] | ChannelLayoutDragItem['type'][];
  dropIndicatorInset?: number;
  dragLabel?: string;
  onDrop?: (
    item: ChannelLayoutDragItem,
    target: ChannelLayoutDragItem,
    position: CategoryDropPosition,
  ) => void;
  onKeyboardMove?: (item: ChannelLayoutDragItem, offset: -1 | 1) => void;
};

export function DragDropSurface({children}: DragDropSurfaceProps) {
  return children;
}
