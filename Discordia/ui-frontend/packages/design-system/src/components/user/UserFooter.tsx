import {Pressable, StyleSheet, View} from 'react-native';

import {colors, radii, spacing} from '../../tokens';
import {Icon} from '../icons/Icon';
import {Text} from '../Text';
import {UserIdentityButton} from './UserIdentityButton';
import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';

import type {CompactProfile, EditableUserProfile} from './types';

export type UserFooterProps = {
  profile: EditableUserProfile | CompactProfile | null;
  avatarUri: string | null;
  onPress: () => void;
  muted: boolean;
  deafened: boolean;
  onToggleMute: () => void;
  onToggleDeafen: () => void;
};

export function UserFooter({
  profile,
  avatarUri,
  onPress,
  muted,
  deafened,
  onToggleMute,
  onToggleDeafen,
}: UserFooterProps) {
  const displayedProfile = profile;
  const name =
    displayedProfile?.alias.trim() || displayedProfile?.username || '';
  const statusColor =
    displayedProfile?.state === 'do-not-disturb'
      ? colors.danger
      : displayedProfile?.state === 'idle'
        ? colors.warning
        : displayedProfile?.state === 'online'
          ? colors.success
          : colors.pending;
  const statusText =
    profile && 'statusText' in profile ? profile.statusText.trim() : '';
  const compactDescription =
    profile && !('statusText' in profile) ? profile.description.trim() : '';
  const availabilityText =
    displayedProfile?.state === 'do-not-disturb'
      ? 'No molestar'
      : displayedProfile?.state === 'idle'
        ? 'Ausente'
        : displayedProfile?.state === 'hidden'
          ? 'Invisible'
          : 'En línea';

  return (
    <View style={styles.footer}>
      {displayedProfile ? (
        <UserIdentityButton
          accessibilityLabel="Abrir perfil"
          avatarLabel={name.slice(0, 1).toUpperCase()}
          avatarColor={
            displayedProfile.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR
          }
          avatarUri={avatarUri ?? displayedProfile.photo ?? null}
          avatarCrop={displayedProfile.avatarCrop}
          stateColor={statusColor}
          name={name}
          status={statusText || compactDescription || availabilityText}
          onPress={onPress}
          style={styles.profileButton}
          avatarTestID="profile-footer-avatar"
          indicatorTestID="profile-footer-state-indicator"
          statusTestID="footer-state-text"
          statusContainerTestID="profile-footer-status-row"
        />
      ) : (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Abrir perfil"
          onPress={onPress}
          testID="profile-footer-loading"
          style={({pressed}) => [
            styles.profileButton,
            styles.profileFallback,
            pressed && styles.profileFallbackPressed,
          ]}>
          <Icon name="person" color={colors.textPrimary} />
          <Text variant="body" style={styles.profileFallbackText}>
            Perfil
          </Text>
        </Pressable>
      )}
      <View style={styles.audioControls}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={
            muted ? 'Activar micrófono' : 'Silenciar micrófono'
          }
          accessibilityState={{selected: muted}}
          onPress={onToggleMute}
          disabled={deafened}
          style={[
            styles.audioButton,
            muted && styles.audioButtonActive,
            deafened && styles.audioButtonDisabled,
          ]}>
          <View style={styles.deafenIcon}>
            <Icon
              name="microphone"
              color={muted || deafened ? colors.danger : colors.textMuted}
              width={22}
              height={22}
            />
            {muted || deafened ? <View style={styles.deafenSlash} /> : null}
          </View>
        </Pressable>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={deafened ? 'Dejar de ensordecer' : 'Ensordecer'}
          accessibilityState={{selected: deafened}}
          onPress={onToggleDeafen}
          style={[styles.audioButton, deafened && styles.audioButtonActive]}>
          <View style={styles.deafenIcon}>
            <Icon
              name="headphones"
              color={deafened ? colors.danger : colors.textMuted}
              width={22}
              height={22}
            />
            {deafened ? <View style={styles.deafenSlash} /> : null}
          </View>
        </Pressable>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  footer: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    padding: spacing.sm,
    borderTopWidth: StyleSheet.hairlineWidth,
    borderTopColor: colors.divider,
  },
  profileButton: {
    flex: 1,
    minWidth: 0,
    paddingHorizontal: 0,
  },
  profileFallback: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.md,
  },
  profileFallbackPressed: {backgroundColor: colors.iconButtonPress},
  profileFallbackText: {color: colors.textPrimary},
  audioControls: {
    flexDirection: 'row',
    flexShrink: 0,
    gap: 2,
  },
  audioButton: {
    width: 32,
    height: 32,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
  },
  audioButtonActive: {
    backgroundColor: colors.dangerSurface,
  },
  audioButtonDisabled: {
    opacity: 0.55,
  },
  deafenIcon: {
    width: 22,
    height: 22,
    alignItems: 'center',
    justifyContent: 'center',
  },
  deafenSlash: {
    position: 'absolute',
    width: 26,
    height: 2,
    borderRadius: 1,
    backgroundColor: colors.danger,
    transform: [{rotate: '-45deg'}],
  },
});
