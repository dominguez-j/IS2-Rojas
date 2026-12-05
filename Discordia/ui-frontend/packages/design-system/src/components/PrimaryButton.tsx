import {ActivityIndicator, Pressable, StyleSheet} from 'react-native';
import Animated, {
  useAnimatedStyle,
  useSharedValue,
  withSpring,
} from 'react-native-reanimated';

import {colors, radii, spacing} from '../tokens';
import {Text} from './Text';

export type PrimaryButtonProps = {
  title: string;
  onPress: () => void;
  disabled?: boolean;
  loading?: boolean;
  testID?: string;
  accessibilityLabel?: string;
};

const AnimatedPressable = Animated.createAnimatedComponent(Pressable);

export function PrimaryButton({
  title,
  onPress,
  disabled = false,
  loading = false,
  testID,
  accessibilityLabel,
}: PrimaryButtonProps) {
  const isDisabled = disabled || loading;
  const scale = useSharedValue(1);

  const pressStyle = useAnimatedStyle(() => ({
    transform: [{scale: scale.value}],
  }));

  return (
    <AnimatedPressable
      testID={testID}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel ?? title}
      style={[styles.button, isDisabled ? styles.disabled : null, pressStyle]}
      onPress={onPress}
      onPressIn={() => {
        // react-hooks/immutability no reconoce las SharedValue de Reanimated:
        // asignar `.value` es su API pública, no una mutación de estado de React.
        // eslint-disable-next-line react-hooks/immutability
        scale.value = withSpring(0.96, {damping: 15, stiffness: 300});
      }}
      onPressOut={() => {
        // eslint-disable-next-line react-hooks/immutability
        scale.value = withSpring(1, {damping: 15, stiffness: 300});
      }}
      disabled={isDisabled}>
      {loading ? (
        <ActivityIndicator color={colors.accentText} />
      ) : (
        <Text variant="button">{title}</Text>
      )}
    </AnimatedPressable>
  );
}

const styles = StyleSheet.create({
  button: {
    backgroundColor: colors.accent,
    borderRadius: radii.md,
    paddingVertical: 16,
    alignItems: 'center',
    marginTop: spacing.sm,
  },
  disabled: {
    opacity: 0.7,
  },
});
