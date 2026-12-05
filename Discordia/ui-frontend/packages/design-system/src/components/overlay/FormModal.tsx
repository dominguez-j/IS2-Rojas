import type {ReactNode} from 'react';
import {ScrollView, StyleSheet, View} from 'react-native';
import Animated, {FadeIn} from 'react-native-reanimated';

import {colors, spacing} from '../../tokens';
import {ModalBackdrop} from './ModalBackdrop';
import {CloseButton} from './CloseButton';

export type FormModalProps = {
  children: ReactNode;
  blurred?: boolean;
  onClose?: () => void;
  closeLabel: string;
  testID?: string;
  compact?: boolean;
};

export function FormModal({
  children,
  blurred = true,
  onClose,
  closeLabel,
  testID,
  compact = false,
}: FormModalProps) {
  return (
    <View style={styles.overlay} testID={testID}>
      <ModalBackdrop
        accessibilityLabel={closeLabel}
        blurred={blurred}
        onPress={onClose}
        testID={testID ? `${testID}-backdrop` : undefined}
      />
      <Animated.View
        accessibilityViewIsModal
        entering={FadeIn.duration(200)}
        style={compact ? [styles.dialog, styles.dialogCompact] : styles.dialog}>
        <CloseButton onClose={onClose} />
        {compact ? (
          <ScrollView
            keyboardShouldPersistTaps="handled"
            style={styles.compactScroll}>
            {children}
          </ScrollView>
        ) : (
          children
        )}
      </Animated.View>
    </View>
  );
}

const styles = StyleSheet.create({
  overlay: {
    ...StyleSheet.absoluteFill,
    alignItems: 'center',
    justifyContent: 'center',
    padding: spacing.md,
    zIndex: 100,
  },
  dialog: {
    position: 'relative',
    width: '100%',
    maxWidth: 520,
    maxHeight: '90%',
    padding: spacing.xl,
    paddingTop: spacing.xl,
    backgroundColor: colors.card,
    borderRadius: 16,
    borderWidth: 1,
    borderColor: colors.divider,
    zIndex: 1,
  },
  dialogCompact: {padding: spacing.md, paddingTop: 52},
  compactScroll: {flexGrow: 0, flexShrink: 1},
  closeButton: {
    position: 'absolute',
    top: spacing.sm,
    right: spacing.sm,
    width: 36,
    height: 36,
    borderRadius: 18,
    backgroundColor: colors.input,
    justifyContent: 'center',
    alignItems: 'center',
    zIndex: 2,
  },
  closeButtonText: {
    color: colors.textPrimary,
    fontSize: 20,
    lineHeight: 24,
  },
});
