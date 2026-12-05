import {Icon, type IconProps} from './Icon';
import {IconName} from './IconsMap';
import {Pressable, StyleSheet} from 'react-native';
import Animated, {
  interpolateColor,
  useAnimatedStyle,
  useSharedValue,
  withTiming,
} from 'react-native-reanimated';
import {colors, minTouchTarget} from '../../tokens';

interface PressableIconProps extends Omit<IconProps, 'name'> {
  mainName: IconName;
  altName: IconName;
  toggle: boolean;
  mainTitle: string;
  altTitle: string;
  disabled: boolean;
  hoverAnimated?: boolean;
  pressAnimated?: boolean;
  onPress?: () => void;
}

const AnimatedPressable = Animated.createAnimatedComponent(Pressable);

export function PressableIcon({
  mainName,
  altName,
  toggle,
  mainTitle,
  altTitle,
  disabled,
  onPress,
  hoverAnimated = false,
  pressAnimated = false,
  ...props
}: PressableIconProps) {
  const hoveredCircleScale = useSharedValue(0);
  const pressedCircleScale = useSharedValue(0);

  const animatedStyle = useAnimatedStyle(() => ({
    backgroundColor: interpolateColor(
      pressedCircleScale.value,
      [0, 1],
      [
        interpolateColor(
          hoveredCircleScale.value,
          [0, 1],
          ['transparent', colors.iconButtonHover],
        ),
        colors.iconButtonPress,
      ],
    ),
    transform: [{scale: 1 - pressedCircleScale.value * 0.04}],
  }));

  return (
    <AnimatedPressable
      accessibilityRole="button"
      // No debe entrar en el orden de tabulación: desde los campos de
      // contraseña el Tab debe saltar al siguiente campo o botón.
      tabIndex={-1}
      accessibilityLabel={toggle ? altTitle : mainTitle}
      accessibilityState={{disabled}}
      disabled={disabled}
      onHoverIn={() => {
        if (disabled || !hoverAnimated) return;
        // eslint-disable-next-line react-hooks/immutability
        hoveredCircleScale.value = withTiming(1, {duration: 150});
      }}
      onHoverOut={() => {
        // eslint-disable-next-line react-hooks/immutability
        hoveredCircleScale.value = withTiming(0, {duration: 150});
      }}
      onPressIn={() => {
        if (disabled || !pressAnimated) return;
        // eslint-disable-next-line react-hooks/immutability
        pressedCircleScale.value = withTiming(1, {duration: 150});
      }}
      onPressOut={() => {
        // eslint-disable-next-line react-hooks/immutability
        pressedCircleScale.value = withTiming(0, {duration: 150});
      }}
      onPress={onPress}
      style={[styles.icon, animatedStyle, disabled && styles.disabled]}>
      <Icon
        name={toggle ? altName : mainName}
        color={colors.textPrimary}
        {...props}
      />
    </AnimatedPressable>
  );
}

const styles = StyleSheet.create({
  icon: {
    width: minTouchTarget,
    height: minTouchTarget,
    flexShrink: 0,
    borderRadius: minTouchTarget / 2,
    alignItems: 'center',
    justifyContent: 'center',
  },
  disabled: {
    opacity: 0.7,
  },
});
