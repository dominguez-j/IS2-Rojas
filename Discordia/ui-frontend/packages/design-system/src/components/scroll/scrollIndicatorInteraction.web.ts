import type {ComponentProps} from 'react';
import type {View} from 'react-native';

import type {ScrollIndicatorInteractionOptions} from './scrollIndicatorInteraction';

const clamp01 = (value: number) => Math.min(1, Math.max(0, value));

/** Agrega hover y arrastre con mouse únicamente al bundle web. */
export function scrollIndicatorInteractionProps({
  setHovered,
  onThumbDrag,
  trackHeight,
  thumbHeight,
  thumbFraction,
  thumbOffset,
}: ScrollIndicatorInteractionOptions): ComponentProps<typeof View> {
  const startThumbDrag = (event: {
    clientY: number;
    preventDefault: () => void;
  }) => {
    event.preventDefault();
    if (!onThumbDrag || trackHeight <= 0) return;

    const startY = event.clientY;
    const travel = Math.max(trackHeight - thumbHeight, 1);
    const contentSpan =
      thumbFraction > 0 ? trackHeight / thumbFraction - trackHeight : 0;
    const startTop = thumbOffset * travel;
    const handleMove = (moveEvent: MouseEvent) => {
      const ratio = clamp01(
        startTop / travel + (moveEvent.clientY - startY) / travel,
      );
      onThumbDrag(ratio * contentSpan);
    };
    const handleUp = () => {
      window.removeEventListener('mousemove', handleMove);
      window.removeEventListener('mouseup', handleUp);
    };
    window.addEventListener('mousemove', handleMove);
    window.addEventListener('mouseup', handleUp);
  };

  return {
    onMouseEnter: () => setHovered(true),
    onMouseLeave: () => setHovered(false),
    onMouseDown: startThumbDrag,
  } as unknown as ComponentProps<typeof View>;
}
