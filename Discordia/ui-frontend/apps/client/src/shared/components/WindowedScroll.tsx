import {useCallback, useRef, type ReactNode} from 'react';
import {
  StyleSheet,
  View,
  type ScrollView,
  type StyleProp,
  type ViewStyle,
} from 'react-native';
import {
  CustomScroll,
  Text,
  SecondaryButton,
  spacing,
} from '@discordia/design-system';
import {useSlidingWindowAnchor} from '../hooks/useSlidingWindowAnchor';
import type {WindowDirection} from '../cache/SlidingWindow';

export type ListWindow = {offset: number; total: number; items: unknown[]};
type RowRef = (id: string, node: View | null) => void;

export function WindowedScroll({
  ids,
  window,
  batchSize,
  loading = false,
  move,
  children,
  testID,
  contentContainerStyle,
}: {
  ids: string[];
  window?: ListWindow | null;
  batchSize: number;
  loading?: boolean;
  move?: (direction: WindowDirection) => Promise<void>;
  contentContainerStyle?: StyleProp<ViewStyle>;
  children: (rowRef: RowRef) => ReactNode;
  testID?: string;
}) {
  const scroll = useRef<ScrollView>(null);
  const offset = useRef(0);
  const scrollTo = useCallback(
    (y: number) => scroll.current?.scrollTo({y, animated: false}),
    [],
  );
  const anchor = useSlidingWindowAnchor(
    ids,
    batchSize,
    window?.offset ?? 0,
    offset,
    scrollTo,
    move,
  );
  const request = (direction: WindowDirection) => {
    if (loading) return;
    if (ids.length) anchor.request(direction);
    else void move?.(direction);
  };
  const previous = !!window && window.offset > 0;
  const next = !!window && window.offset + window.items.length < window.total;
  return (
    <CustomScroll
      scrollRef={scroll}
      testID={testID}
      style={styles.scroll}
      contentContainerStyle={[styles.content, contentContainerStyle]}
      keyboardShouldPersistTaps="handled"
      scrollEventThrottle={16}
      onScroll={event => {
        const {contentOffset, contentSize, layoutMeasurement} =
          event.nativeEvent;
        const delta = contentOffset.y - offset.current;
        offset.current = contentOffset.y;
        if (loading) return;
        if (delta < 0 && contentOffset.y < 48 && previous) request('backward');
        if (
          delta > 0 &&
          contentOffset.y + layoutMeasurement.height >=
            contentSize.height - 48 &&
          next
        )
          request('forward');
      }}>
      {previous ? (
        <SecondaryButton
          title="Mostrar anteriores"
          onPress={() => request('backward')}
          disabled={loading}
        />
      ) : null}
      {children(anchor.setRow)}
      {loading ? (
        <Text variant="muted" style={styles.loading}>
          Cargando...
        </Text>
      ) : null}
      {next && !loading ? (
        <SecondaryButton
          title="Mostrar más"
          onPress={() => request('forward')}
        />
      ) : null}
    </CustomScroll>
  );
}

const styles = StyleSheet.create({
  scroll: {flex: 1, minHeight: 0},
  content: {paddingVertical: spacing.sm, gap: spacing.sm},
  loading: {textAlign: 'center', padding: spacing.md},
});
