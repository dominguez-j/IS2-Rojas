import {Pressable, StyleSheet, View} from 'react-native';
import type {StyleProp, ViewStyle} from 'react-native';
import {useState} from 'react';
import type {ReactNode} from 'react';

import {colors, radii, spacing} from '../../tokens';
import {StateAvatar} from '../StateAvatar';
import {Text} from '../Text';
import type {AvatarCrop} from '@discordia/contracts';

export type UserIdentityButtonProps = {
  name: string;
  /** Elemento junto al nombre, p. ej. el ícono de propietario del servidor. */
  nameAccessory?: ReactNode;
  status: string;
  avatarLabel: string;
  avatarColor?: string;
  avatarUri?: string | null;
  avatarCrop?: AvatarCrop | null;
  stateColor: string;
  accessibilityLabel: string;
  onPress?: () => void;
  selected?: boolean;
  dimmed?: boolean;
  secondaryStatus?: string;
  style?: StyleProp<ViewStyle>;
  testID?: string;
  avatarContainerTestID?: string;
  avatarTestID?: string;
  indicatorTestID?: string;
  statusTestID?: string;
  statusContainerTestID?: string;
};

export function UserIdentityButton({
  name,
  nameAccessory,
  status,
  avatarLabel,
  avatarColor,
  avatarUri,
  avatarCrop,
  stateColor,
  accessibilityLabel,
  onPress,
  selected = false,
  dimmed = false,
  secondaryStatus,
  style,
  testID,
  avatarContainerTestID,
  avatarTestID,
  indicatorTestID,
  statusTestID,
  statusContainerTestID,
}: UserIdentityButtonProps) {
  const [hovered, setHovered] = useState(false);

  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={accessibilityLabel}
      accessibilityState={{selected, disabled: !onPress}}
      disabled={!onPress}
      onPress={onPress}
      testID={testID}
      onHoverIn={() => setHovered(true)}
      onHoverOut={() => setHovered(false)}
      style={({pressed}) => [
        styles.button,
        style,
        selected ? styles.selected : null,
        pressed ? styles.pressed : null,
        !selected && hovered ? styles.hovered : null,
      ]}>
      <View style={styles.avatarContainer} testID={avatarContainerTestID}>
        <StateAvatar
          label={avatarLabel}
          color={avatarColor}
          size={32}
          uri={avatarUri}
          crop={avatarCrop}
          testID={avatarTestID}
          stateColor={stateColor}
          indicatorTestID={indicatorTestID}
        />
      </View>
      <View style={[styles.text, dimmed ? styles.dimmed : null]}>
        {nameAccessory ? (
          <View style={styles.nameRow}>
            <Text
              variant="body"
              numberOfLines={1}
              style={styles.nameWithAccessory}>
              {name}
            </Text>
            {nameAccessory}
          </View>
        ) : (
          <Text variant="body" numberOfLines={1}>
            {name}
          </Text>
        )}
        <View style={styles.statusContainer} testID={statusContainerTestID}>
          <Text variant="muted" numberOfLines={1} testID={statusTestID}>
            {status}
          </Text>
        </View>
        {secondaryStatus ? (
          <Text variant="muted" numberOfLines={1}>
            {secondaryStatus}
          </Text>
        ) : null}
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  button: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: 44,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
  },
  selected: {
    backgroundColor: colors.input,
  },
  hovered: {
    backgroundColor: colors.iconButtonHover,
  },
  pressed: {
    backgroundColor: colors.iconButtonPress,
  },
  avatarContainer: {
    width: 32,
    height: 32,
    position: 'relative',
  },
  text: {
    flex: 1,
    minWidth: 0,
    gap: 2,
  },
  nameRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minWidth: 0,
  },
  nameWithAccessory: {
    flexShrink: 1,
  },
  dimmed: {
    opacity: 0.5,
  },
  statusContainer: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
  },
});
