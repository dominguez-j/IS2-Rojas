import {StyleSheet, TouchableOpacity} from 'react-native';

import {
  Icon,
  colors,
  spacing,
  minTouchTarget,
  radii,
} from '@discordia/design-system';

type BackButtonProps = {
  onPress: () => void;
  accessibilityLabel?: string;
};

export function BackButton({
  onPress,
  accessibilityLabel = 'Volver',
}: BackButtonProps) {
  return (
    <TouchableOpacity
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      style={styles.button}
      onPress={onPress}>
      <Icon name="arrowBack" color={colors.textMuted} width={24} height={24} />
    </TouchableOpacity>
  );
}

const styles = StyleSheet.create({
  button: {
    minHeight: minTouchTarget,
    minWidth: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    marginRight: spacing.sm,
    borderRadius: radii.md,
  },
});
