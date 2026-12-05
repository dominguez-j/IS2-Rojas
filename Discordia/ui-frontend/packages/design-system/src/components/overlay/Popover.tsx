import {useEffect, useState} from 'react';
import type {ReactNode, RefObject} from 'react';
import {
  Modal,
  Platform,
  Pressable,
  StyleSheet,
  View,
  useWindowDimensions,
} from 'react-native';
import type {LayoutChangeEvent} from 'react-native';

import {spacing} from '../../tokens';

type AnchorLayout = {x: number; y: number; width: number; height: number};

export type PopoverProps = {
  accessibilityLabel: string;
  anchorRef: RefObject<View | null>;
  children: ReactNode;
  onClose: () => void;
  visible: boolean;
  placement?: 'top' | 'bottom';
  alignment?: 'left' | 'right';
  testID?: string;
};

export function Popover({
  accessibilityLabel,
  anchorRef,
  children,
  onClose,
  visible,
  placement = 'bottom',
  alignment = 'left',
  testID,
}: PopoverProps) {
  const {width: viewportWidth, height: viewportHeight} = useWindowDimensions();
  const [anchor, setAnchor] = useState<AnchorLayout | null>(null);
  const [popoverSize, setPopoverSize] = useState({width: 0, height: 0});

  useEffect(() => {
    if (!visible) return;

    anchorRef.current?.measureInWindow((x, y, width, height) => {
      setAnchor({x, y, width, height});
    });
  }, [anchorRef, viewportHeight, viewportWidth, visible]);

  const measurePopover = (event: LayoutChangeEvent) => {
    const {width, height} = event.nativeEvent.layout;
    setPopoverSize(current =>
      current.width === width && current.height === height
        ? current
        : {width, height},
    );
  };

  const width = Math.min(popoverSize.width, viewportWidth - spacing.md);
  const height = Math.min(popoverSize.height, viewportHeight - spacing.md);
  const activeAnchor = visible ? anchor : null;
  const preferredLeft =
    activeAnchor && alignment === 'right'
      ? activeAnchor.x + activeAnchor.width - width
      : (activeAnchor?.x ?? spacing.sm);
  const left = Math.max(
    spacing.sm,
    Math.min(viewportWidth - width - spacing.sm, preferredLeft),
  );
  const preferredTop =
    activeAnchor && placement === 'top'
      ? activeAnchor.y - height - spacing.xs
      : activeAnchor
        ? activeAnchor.y + activeAnchor.height + spacing.xs
        : spacing.sm;
  const fitsPreferred =
    preferredTop >= spacing.sm &&
    preferredTop + height <= viewportHeight - spacing.sm;
  const alternateTop =
    activeAnchor && placement === 'top'
      ? activeAnchor.y + activeAnchor.height + spacing.xs
      : (activeAnchor?.y ?? spacing.sm) - height - spacing.xs;
  const top = fitsPreferred
    ? preferredTop
    : Math.max(
        spacing.sm,
        Math.min(viewportHeight - height - spacing.sm, alternateTop),
      );

  return (
    <Modal
      visible={visible}
      transparent
      animationType="none"
      onRequestClose={onClose}
      statusBarTranslucent>
      <View style={styles.overlay}>
        <Pressable
          testID={testID ? `${testID}-backdrop` : undefined}
          accessibilityRole="button"
          accessibilityLabel={accessibilityLabel}
          style={StyleSheet.absoluteFill}
          onPress={onClose}
        />
        <View
          testID={testID}
          onLayout={measurePopover}
          style={[
            styles.content,
            {
              left,
              top,
              maxWidth: viewportWidth - spacing.md,
              maxHeight: viewportHeight - spacing.md,
              opacity: activeAnchor ? 1 : 0,
            },
          ]}>
          {children}
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
  },
  content: {
    position: 'absolute',
    zIndex: 1000,
    ...Platform.select({
      web: {
        boxShadow: '0px 4px 12px rgba(0, 0, 0, 0.15)',
      },
      native: {
        elevation: 1000,
      },
    }),
  },
});
