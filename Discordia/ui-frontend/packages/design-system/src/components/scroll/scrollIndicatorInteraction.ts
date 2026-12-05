import type {ComponentProps} from 'react';
import type {View} from 'react-native';

export type ScrollIndicatorInteractionOptions = {
  setHovered: (hovered: boolean) => void;
  onThumbDrag?: (scrollTop: number) => void;
  trackHeight: number;
  thumbHeight: number;
  thumbFraction: number;
  thumbOffset: number;
};

/** En native el contenido se desplaza directamente con el gesto táctil. */
export function scrollIndicatorInteractionProps(
  _options: ScrollIndicatorInteractionOptions,
): ComponentProps<typeof View> {
  return {};
}
