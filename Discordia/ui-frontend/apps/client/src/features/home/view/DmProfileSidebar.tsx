import {Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  CustomStatus,
  StateAvatar,
  ReadOnlyField,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

import type {PublicUserSummary} from '../../server/model/ServerModel';
import {getStateColor} from '../../../shared/utils/memberState';
import {formatMemberSince} from '../../../shared/format/memberSince';
import {BackButton} from '../../../shared/components/BackButton';
import {PanelHeader} from '../../../shared/components/PanelHeader';

export function DmProfileSidebar({
  user,
  compact = false,
  onBack,
  backLabel = 'Volver al chat',
  onAvatarPress,
  onViewFullProfile,
}: {
  user: PublicUserSummary & {
    joinedAt?: string;
    lastMessagePreview?: string;
  };
  compact?: boolean;
  onBack?: () => void;
  backLabel?: string;
  onAvatarPress: () => void;
  onViewFullProfile?: () => void;
}) {
  const memberSince = user.joinedAt ?? user.createdAt;

  return (
    <View
      style={[styles.column, compact ? styles.columnCompact : null]}
      testID="dm-profile-sidebar">
      <PanelHeader>
        {onBack ? (
          <BackButton onPress={onBack} accessibilityLabel={backLabel} />
        ) : null}
        <Text variant="body" style={styles.headerText}>
          Perfil
        </Text>
      </PanelHeader>

      <CustomScroll
        style={styles.scroll}
        contentContainerStyle={styles.content}>
        <View style={styles.identity} testID="dm-profile-identity">
          <View
            style={styles.avatarStatusRow}
            testID="dm-profile-avatar-status-row">
            <Pressable
              style={styles.avatarButton}
              accessibilityRole="button"
              accessibilityLabel={`Ampliar foto del perfil de ${user.name}`}
              onPress={onAvatarPress}>
              <StateAvatar
                label={user.initials}
                color={user.color}
                uri={user.photo}
                crop={user.avatarCrop}
                size={80}
                testID="dm-profile-avatar"
                stateColor={getStateColor(user.state)}
                indicatorTestID="dm-profile-state"
              />
            </Pressable>
            {user.statusText?.trim() ? (
              <View style={styles.identityStatus}>
                <CustomStatus
                  value={user.statusText}
                  bubble
                  testID="dm-profile-custom-status"
                />
              </View>
            ) : null}
          </View>
          <View style={styles.identityText}>
            <Text variant="title" style={styles.name} numberOfLines={2}>
              {user.name}
            </Text>
            <Text variant="muted" numberOfLines={1}>
              @{user.username ?? user.name}
            </Text>
          </View>
        </View>

        {memberSince ? (
          <ReadOnlyField label="Miembro desde">
            <Text variant="body">
              {formatMemberSince(memberSince) ?? memberSince}
            </Text>
          </ReadOnlyField>
        ) : null}
        {onViewFullProfile ? (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Ver perfil completo de ${user.name}`}
            testID="dm-view-full-profile"
            style={styles.fullProfileButton}
            onPress={onViewFullProfile}>
            <Text variant="button" style={styles.fullProfileButtonText}>
              Ver perfil completo
            </Text>
          </Pressable>
        ) : null}
      </CustomScroll>
    </View>
  );
}

const styles = StyleSheet.create({
  column: {
    width: 280,
    flexShrink: 0,
    backgroundColor: colors.card,
    borderLeftWidth: StyleSheet.hairlineWidth,
    borderLeftColor: colors.divider,
  },
  columnCompact: {
    width: undefined,
    flex: 1,
    borderLeftWidth: 0,
  },
  header: {
    height: 56,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.md,
    borderBottomWidth: StyleSheet.hairlineWidth,
    borderBottomColor: colors.divider,
  },
  back: {
    marginRight: spacing.sm,
    paddingVertical: spacing.xs,
    paddingRight: spacing.xs,
  },
  headerText: {
    fontWeight: '700',
  },
  scroll: {
    flex: 1,
  },
  content: {
    padding: spacing.md,
    gap: spacing.lg,
  },
  identity: {
    flexDirection: 'column',
    alignItems: 'flex-start',
    gap: spacing.md,
    paddingVertical: spacing.md,
  },
  avatarStatusRow: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'flex-start',
    gap: spacing.sm,
  },
  avatarButton: {
    position: 'relative',
    flexShrink: 0,
  },
  identityStatus: {
    flex: 1,
    minWidth: 0,
    alignItems: 'flex-start',
  },
  identityText: {
    width: '100%',
    minWidth: 0,
    alignItems: 'flex-start',
    gap: spacing.xs,
  },
  name: {
    maxWidth: '100%',
    textAlign: 'left',
  },
  fullProfileButton: {
    minHeight: 44,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  fullProfileButtonText: {
    color: colors.accent,
  },
});
