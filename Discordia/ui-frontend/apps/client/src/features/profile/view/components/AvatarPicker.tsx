import {useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {StateAvatar, Text, colors} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

type AvatarPickerProps = {
  alias: string;
  avatarUri: string | null;
  crop?: AvatarCrop | null;
  fallbackColor: string;
  stateColor: string;
  size?: number;
  onPreview: () => void;
};

export function AvatarPicker({
  alias,
  avatarUri,
  crop,
  fallbackColor,
  stateColor,
  size = 96,
  onPreview,
}: AvatarPickerProps) {
  const [hovered, setHovered] = useState(false);
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel="Ver imagen de perfil"
      style={{width: size, height: size, borderRadius: size / 2}}
      onHoverIn={() => setHovered(true)}
      onHoverOut={() => setHovered(false)}
      onPress={onPreview}>
      <StateAvatar
        label={alias.trim().slice(0, 1).toUpperCase() || '?'}
        color={fallbackColor}
        size={size}
        uri={avatarUri}
        crop={crop}
        testID="profile-avatar"
        stateColor={stateColor}
        indicatorTestID="profile-state-indicator">
        {hovered ? (
          <View
            style={[styles.hoverOverlay, {borderRadius: size / 2}]}
            testID="profile-avatar-hover-overlay">
            <Text variant="body" style={styles.hoverText}>
              Ver foto
            </Text>
          </View>
        ) : null}
      </StateAvatar>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  hoverOverlay: {
    position: 'absolute',
    top: 0,
    right: 0,
    bottom: 0,
    left: 0,
    pointerEvents: 'none',
    backgroundColor: colors.overlay,
    alignItems: 'center',
    justifyContent: 'center',
  },
  hoverText: {color: colors.textPrimary, fontWeight: '600'},
});
