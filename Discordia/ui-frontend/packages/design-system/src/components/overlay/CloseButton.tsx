import {Pressable, StyleSheet} from 'react-native';

import {colors, spacing} from '../../tokens';
import {Text} from '../Text';

export type CloseButtonProps = {
  onClose?: () => void;
  testID?: string;
};

export function CloseButton({onClose, testID}: CloseButtonProps) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel="Cerrar"
      style={styles.button}
      onPress={onClose ?? (() => {})}
      testID={testID}>
      <Text variant="title" style={styles.text}>
        ✕
      </Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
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
  text: {
    color: colors.textPrimary,
    fontSize: 20,
    lineHeight: 24,
  },
});
