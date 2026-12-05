import {useState} from 'react';
import type {ComponentProps} from 'react';
import {View} from 'react-native';

import {colors} from '../../tokens';
import {preserveFocusProps} from '../preserveFocusProps';
import {scrollIndicatorInteractionProps} from './scrollIndicatorInteraction';
import type {ScrollIndicatorMetrics} from './useScrollIndicator';

export type ScrollIndicatorProps = ScrollIndicatorMetrics & {
  /** Color del thumb en reposo. En hover se ilumina con el accent. */
  color?: string;
  /** Ancho de la pista y el thumb en píxeles. */
  indicatorWidth?: number;
  testID?: string;
  /** Se reporta la altura de la pista para calcular el thumb. */
  onLayoutTrack?: ComponentProps<typeof View>['onLayout'];
  /**
   * Arrastre del thumb (solo web: en touch se arrastra el contenido).
   * Recibe el scrollTop destino para aplicar en la vista con scroll.
   */
  onThumbDrag?: (scrollTop: number) => void;
};

const MIN_THUMB_HEIGHT = 24;

/**
 * Pista + thumb de scroll personalizados. Se posiciona de forma absoluta
 * dentro de un contenedor relativo junto a la vista con scroll.
 */
export function ScrollIndicator({
  trackHeight,
  thumbFraction,
  thumbOffset,
  color = colors.placeholder,
  indicatorWidth = 8,
  testID,
  onLayoutTrack,
  onThumbDrag,
}: ScrollIndicatorProps) {
  const [hovered, setHovered] = useState(false);

  const thumbHeight =
    trackHeight <= 0
      ? 0
      : Math.max(
          trackHeight * thumbFraction,
          Math.min(MIN_THUMB_HEIGHT, trackHeight),
        );
  const thumbTop = thumbOffset * Math.max(trackHeight - thumbHeight, 0);
  const contentScrollable = thumbFraction < 1;

  if (!contentScrollable) return null;

  const interactionProps = scrollIndicatorInteractionProps({
    setHovered,
    onThumbDrag,
    trackHeight,
    thumbHeight,
    thumbFraction,
    thumbOffset,
  });

  return (
    <View
      testID={testID}
      style={[
        styles.track,
        {width: indicatorWidth, borderRadius: indicatorWidth / 2},
      ]}
      onLayout={onLayoutTrack}
      {...preserveFocusProps}>
      {trackHeight > 0 ? (
        <View
          testID={testID ? `${testID}-thumb` : undefined}
          style={[
            styles.thumb,
            {
              backgroundColor: hovered ? colors.accent : color,
              width: indicatorWidth,
              height: thumbHeight,
              top: thumbTop,
              borderRadius: indicatorWidth / 2,
            },
          ]}
          {...interactionProps}
        />
      ) : null}
    </View>
  );
}

const styles = {
  track: {
    position: 'absolute',
    top: 4,
    bottom: 4,
    right: 2,
    width: 8,
    zIndex: 2,
    elevation: 2,
    borderRadius: 4,
    backgroundColor: colors.input,
  },
  thumb: {
    position: 'absolute',
    right: 0,
    width: 8,
    borderRadius: 4,
  },
} as const;
