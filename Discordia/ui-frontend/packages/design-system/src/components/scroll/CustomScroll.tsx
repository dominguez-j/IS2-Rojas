import type {ComponentProps, RefObject} from 'react';
import {useCallback, useRef} from 'react';
import {Platform, ScrollView, View} from 'react-native';

import {useScrollIndicator} from './useScrollIndicator';
import {ScrollIndicator} from './ScrollIndicator';

export type CustomScrollProps = ComponentProps<typeof ScrollView> & {
  /** Color del thumb en reposo. En hover se ilumina con el accent. */
  indicatorColor?: string;
  /** Ancho visual de la pista y thumb personalizados. */
  indicatorWidth?: number;
  /** Ajusta el ScrollView al contenido cuando su contenedor tiene un alto máximo. */
  contentSized?: boolean;
  /** Ref del ScrollView para manejarlo desde afuera (p. ej. auto-scroll). */
  scrollRef?: RefObject<ScrollView | null>;
};

/**
 * Scroll con indicador personalizado, transversal a web + mobile.
 * En web se oculta la barra nativa (RNW ya lo hace por defecto) y en native
 * los indicadores del SO: siempre se muestra el thumb propio, solo cuando el
 * contenido desborda.
 */
export function CustomScroll({
  children,
  style,
  indicatorColor,
  indicatorWidth,
  contentSized = false,
  scrollRef,
  automaticallyAdjustKeyboardInsets = Platform.OS === 'ios',
  onScroll,
  onLayout,
  onContentSizeChange,
  testID,
  ...rest
}: CustomScrollProps) {
  const indicator = useScrollIndicator();
  const innerScrollRef = useRef<ScrollView>(null);
  const setScrollRef = useCallback(
    (node: ScrollView | null) => {
      innerScrollRef.current = node;
      if (scrollRef) {
        scrollRef.current = node;
      }
    },
    [scrollRef],
  );

  return (
    <View style={[{position: 'relative'}, style]}>
      <ScrollView
        {...rest}
        ref={setScrollRef}
        testID={testID}
        automaticallyAdjustKeyboardInsets={automaticallyAdjustKeyboardInsets}
        style={contentSized ? styles.contentSizedScroll : styles.scroll}
        showsVerticalScrollIndicator={false}
        scrollEventThrottle={16}
        onLayout={event => {
          indicator.onViewportLayout(event);
          onLayout?.(event);
        }}
        onContentSizeChange={(width, height) => {
          indicator.onContentSizeChange(width, height);
          onContentSizeChange?.(width, height);
        }}
        onScroll={event => {
          indicator.onScroll(event);
          onScroll?.(event);
        }}>
        {children}
      </ScrollView>
      <ScrollIndicator
        trackHeight={indicator.trackHeight}
        thumbFraction={indicator.thumbFraction}
        thumbOffset={indicator.thumbOffset}
        color={indicatorColor}
        indicatorWidth={indicatorWidth}
        testID={testID ? `${testID}-indicator` : undefined}
        onLayoutTrack={indicator.onLayout}
        onThumbDrag={y =>
          innerScrollRef.current?.scrollTo({y, animated: false})
        }
      />
    </View>
  );
}

const styles = {
  scroll: {flex: 1},
  contentSizedScroll: {flexGrow: 0, flexShrink: 1},
} as const;
