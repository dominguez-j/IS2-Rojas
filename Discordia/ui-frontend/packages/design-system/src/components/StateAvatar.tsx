import {StyleSheet, View} from 'react-native';

import {Avatar} from './Avatar';
import type {AvatarProps} from './Avatar';
import {colors} from '../tokens';

export type StateAvatarProps = Omit<AvatarProps, 'ringColor'> & {
  stateColor: string;
  indicatorTestID?: string;
};

export function StateAvatar({
  stateColor,
  indicatorTestID,
  children,
  ...avatarProps
}: StateAvatarProps & {children?: React.ReactNode}) {
  const size = avatarProps.size ?? 48;
  const indicatorSize = size >= 72 ? 24 : size >= 40 ? 14 : 10;
  const indicatorBorderWidth = size >= 72 ? 3 : 2;

  return (
    <View
      style={[styles.container, {width: size, height: size}]}
      testID={
        avatarProps.testID ? `${avatarProps.testID}-container` : undefined
      }>
      <Avatar {...avatarProps} ringColor={stateColor} />
      {children}
      <View
        testID={indicatorTestID}
        style={[
          styles.indicator,
          {
            width: indicatorSize,
            height: indicatorSize,
            borderRadius: indicatorSize / 2,
            borderWidth: indicatorBorderWidth,
            backgroundColor: stateColor,
          },
        ]}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    position: 'relative',
    zIndex: 1,
  },
  indicator: {
    position: 'absolute',
    right: 0,
    bottom: 0,
    borderColor: colors.card,
    zIndex: 4,
  },
});
