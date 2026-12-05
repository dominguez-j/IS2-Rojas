import type {ReactNode} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';
import Animated, {
  interpolateColor,
  useAnimatedStyle,
  useSharedValue,
  withSpring,
  withTiming,
} from 'react-native-reanimated';

import {colors, minTouchTarget, radii, spacing} from '../tokens';
import {Text} from './Text';

export type SecondaryButtonProps = {
  title: string;
  /** Ajusta el ancho al contenido sin reducir el objetivo táctil. */
  compact?: boolean;
  accessibilityLabel?: string;
  onPress?: () => void;
  disabled?: boolean;
  /** Ícono opcional a la izquierda del texto (ej. logo de un proveedor). */
  icon?: ReactNode;
  textColor?: string;
  testID?: string;
};

const AnimatedPressable = Animated.createAnimatedComponent(Pressable);

export function SecondaryButton({
  title,
  accessibilityLabel = title,
  onPress,
  disabled = false,
  icon,
  textColor,
  testID,
  compact = false,
}: SecondaryButtonProps) {
  const hovered = useSharedValue(0);
  const pressed = useSharedValue(0);

  const animatedStyle = useAnimatedStyle(() => {
    const restingColor = interpolateColor(
      hovered.value,
      [0, 1],
      [
        colors.button.secondary.background.color,
        colors.button.secondary.background.effects.backgroundHoverColor,
      ],
    );

    return {
      backgroundColor: interpolateColor(
        pressed.value,
        [0, 1],
        [
          restingColor,
          colors.button.secondary.background.effects.backgroundPressedColor,
        ],
      ),
      transform: [{scale: 1 - pressed.value * 0.04}],
    };
  });

  return (
    <AnimatedPressable
      testID={testID}
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      accessibilityState={{disabled}}
      disabled={disabled}
      onHoverIn={() => {
        if (disabled) return;
        // eslint-disable-next-line react-hooks/immutability
        hovered.value = withTiming(1, {duration: 150});
      }}
      onHoverOut={() => {
        // eslint-disable-next-line react-hooks/immutability
        hovered.value = withTiming(0, {duration: 150});
      }}
      onPressIn={() => {
        if (disabled) return;
        // eslint-disable-next-line react-hooks/immutability
        pressed.value = withSpring(1, {damping: 15, stiffness: 300});
      }}
      onPressOut={() => {
        // eslint-disable-next-line react-hooks/immutability
        pressed.value = withSpring(0, {damping: 15, stiffness: 300});
      }}
      onPress={onPress}
      style={[
        styles.button,
        compact && styles.compact,
        animatedStyle,
        disabled && styles.disabled,
      ]}>
      <View style={styles.content}>
        {icon}
        {title ? (
          <Text
            variant="muted"
            style={[styles.text, textColor ? {color: textColor} : null]}>
            {title}
          </Text>
        ) : null}
      </View>
    </AnimatedPressable>
  );
}

const styles = StyleSheet.create({
  button: {
    width: '100%',
    minHeight: minTouchTarget,
    paddingVertical: 16,
    marginTop: spacing.sm,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  compact: {
    width: 'auto',
    minWidth: minTouchTarget,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.sm,
    marginTop: 0,
    alignSelf: 'flex-start',
  },
  content: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.sm,
  },
  disabled: {
    opacity: 0.7,
  },
  text: {
    fontWeight: '600',
    textAlign: 'center',
    color: colors.button.secondary.text.color,
  },
});
