import {
  WindowedScroll,
  type ListWindow,
} from '../../../shared/components/WindowedScroll';
import type {WindowDirection} from '../../../shared/cache/SlidingWindow';
import {usePresenceStatuses} from '../../../shared/realtime/RealtimeProvider';
import {MEMBER_CACHE_LIMITS} from '../../../shared/cache/memberCacheLimits';
import {applyOwnProfileSummary} from '../../../shared/profile/applyOwnProfileSummary';
import {MemberSkeleton} from './MemberSkeleton';
import {
  useCachedOwnProfile,
  usePublicProfileSummaries,
  usePublicProfileStatuses,
} from '../../../shared/profile/ProfileProvider';
import {applyPublicProfileSummary} from '../../../shared/profile/applyPublicProfileSummary';
import {OwnerBadge} from './components/OwnerBadge';
import {useState} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  SearchField,
  Text,
  UserIdentityButton,
  colors,
  spacing,
} from '@discordia/design-system';

import type {
  MemberGroups,
  MemberRoleGroup,
  ServerMember,
} from '../model/ServerModel';
import {
  getMemberStateColor,
  getMemberStateLabel,
  presentedState,
} from '../../../shared/utils/memberState';
import {BackButton} from '../../../shared/components/BackButton';
import {PanelHeader} from '../../../shared/components/PanelHeader';

export function MemberSidebar({
  groups,
  memberWindow,
  loading,
  onWindow,
  ownerUsername,
  onSelectMember,
  selectedMemberId,
  onBack,
  compact = false,
}: {
  groups: MemberGroups;
  memberWindow?: ListWindow | null;
  loading?: boolean;
  onWindow?: (direction: WindowDirection) => Promise<void>;
  ownerUsername?: string;
  onSelectMember?: (memberId: string) => void;
  selectedMemberId?: string | null;
  onBack?: () => void;
  compact?: boolean;
}) {
  const [searchQuery, setSearchQuery] = useState('');

  const usernames = [
    ...groups.online,
    ...groups.roles.flatMap(group => group.members),
  ].map(member => member.username);
  const summaries = usePublicProfileSummaries(usernames, false);
  const ownProfile = useCachedOwnProfile();
  const statuses = usePublicProfileStatuses(usernames);
  const display = (member: ServerMember) => {
    const username = member.username?.toLowerCase();
    const displayed = applyOwnProfileSummary(
      applyPublicProfileSummary(member, username ? summaries[username] : null),
      ownProfile,
    );
    if (
      displayed.profileStatus === 'loading' &&
      username &&
      statuses[username] === 'error'
    )
      return {...displayed, profileStatus: 'error' as const};
    return displayed;
  };
  const displayedGroups = {
    online: groups.online.map(display),
    roles: groups.roles.map(group => ({
      ...group,
      members: group.members.map(display),
    })),
  };
  const query = searchQuery.trim().toLowerCase();
  // Cada parte se filtra por separado para que los encabezados conserven
  // "en línea" y las bandas de rol en la lista ya filtrada.
  const visibleGroups = query
    ? {
        online: filterMembers(displayedGroups.online, query),
        roles: filterRoleGroups(displayedGroups.roles, query),
      }
    : displayedGroups;
  const isFiltered = query.length > 0;
  const hasVisibleMembers =
    visibleGroups.online.length + visibleGroups.roles.length > 0;

  return (
    <View style={[styles.column, compact ? styles.columnCompact : null]}>
      <PanelHeader>
        {onBack ? (
          <BackButton onPress={onBack} accessibilityLabel="Volver al canal" />
        ) : null}
        <Text variant="body" style={styles.headerText}>
          Miembros
        </Text>
      </PanelHeader>

      <SearchField
        testID="member-search"
        placeholder="Buscar miembros"
        value={searchQuery}
        onChangeText={setSearchQuery}
        style={styles.search}
      />

      <WindowedScroll
        testID="member-list"
        ids={[
          ...visibleGroups.roles.flatMap(group => group.members),
          ...visibleGroups.online,
        ].map(member => member.id)}
        window={memberWindow}
        loading={loading}
        move={onWindow}
        batchSize={MEMBER_CACHE_LIMITS.WINDOW_BATCH_SLIDE}>
        {rowRef => (
          <>
            {/* Bandas de rol primero: de mayor a menor posición. */}
            {visibleGroups.roles.map(group => (
              <RoleSection
                rowRef={rowRef}
                key={group.roleName}
                roleName={group.roleName}
                color={group.roleColor}
                ownerUsername={ownerUsername}
                members={group.members}
                onSelectMember={onSelectMember}
                selectedMemberId={selectedMemberId}
              />
            ))}
            <AvailabilitySection
              rowRef={rowRef}
              title="EN LÍNEA"
              ownerUsername={ownerUsername}
              members={visibleGroups.online}
              onSelectMember={onSelectMember}
              selectedMemberId={selectedMemberId}
            />
            {isFiltered && !hasVisibleMembers ? (
              <View style={styles.empty}>
                <Text variant="body" style={styles.emptyTitle}>
                  Sin resultados
                </Text>
                <Text variant="muted" style={styles.emptyDescription}>
                  No se encontraron miembros que coincidan con la búsqueda.
                </Text>
              </View>
            ) : null}
          </>
        )}
      </WindowedScroll>
    </View>
  );
}

/** La búsqueda mira el nombre visible y el usuario: el "@alias" es lo que se escribe. */
function matchesMember(member: ServerMember, query: string): boolean {
  return (
    member.name.toLowerCase().includes(query) ||
    (member.username?.toLowerCase().includes(query) ?? false)
  );
}

function filterMembers(members: ServerMember[], query: string): ServerMember[] {
  return members.filter(member => matchesMember(member, query));
}

/** Descarta las bandas que se quedan sin miembros: su encabezado no debe quedar colgado. */
function filterRoleGroups(
  roleGroups: MemberRoleGroup[],
  query: string,
): MemberRoleGroup[] {
  return roleGroups
    .map(group => ({...group, members: filterMembers(group.members, query)}))
    .filter(group => group.members.length > 0);
}

/**
 * Bloque por disponibilidad: "EN LÍNEA" con los miembros que no tienen rol
 * propio más allá de `@everyone`.
 */
function AvailabilitySection({
  rowRef,
  title,
  members,
  ownerUsername,
  onSelectMember,
  selectedMemberId,
}: {
  rowRef?: (id: string, node: View | null) => void;
  title: string;
  members: ServerMember[];
  ownerUsername?: string;
  onSelectMember?: (memberId: string) => void;
  selectedMemberId?: string | null;
}) {
  if (members.length === 0) {
    return null;
  }

  return (
    <View style={styles.section}>
      <Text variant="label" style={styles.sectionLabel}>
        {`${title} — ${members.length}`}
      </Text>

      {members.map(member => (
        <View key={member.id} ref={node => rowRef?.(member.id, node)}>
          <MemberRow
            ownerUsername={ownerUsername}
            member={member}
            onSelectMember={onSelectMember}
            selectedMemberId={selectedMemberId}
          />
        </View>
      ))}
    </View>
  );
}

/** Banda de los conectados con un rol propio: encabezado con el nombre en su color. */
function RoleSection({
  rowRef,
  roleName,
  color,
  members,
  ownerUsername,
  onSelectMember,
  selectedMemberId,
}: {
  rowRef?: (id: string, node: View | null) => void;
  roleName: string;
  color: string;
  members: ServerMember[];
  ownerUsername?: string;
  onSelectMember?: (memberId: string) => void;
  selectedMemberId?: string | null;
}) {
  return (
    <View style={styles.section}>
      <Text
        variant="label"
        style={[styles.roleLabel, {color}]}
        testID={`member-role-${roleName}`}>
        {`${roleName.toUpperCase()} — ${members.length}`}
      </Text>

      {members.map(member => (
        <View key={member.id} ref={node => rowRef?.(member.id, node)}>
          <MemberRow
            ownerUsername={ownerUsername}
            member={member}
            onSelectMember={onSelectMember}
            selectedMemberId={selectedMemberId}
          />
        </View>
      ))}
    </View>
  );
}

function MemberRow({
  member,
  ownerUsername,
  onSelectMember,
  selectedMemberId,
}: {
  member: ServerMember;
  ownerUsername?: string;
  onSelectMember?: (memberId: string) => void;
  selectedMemberId?: string | null;
}) {
  const presence = usePresenceStatuses([member.username]).get(
    member.username?.toLowerCase() ?? '',
  );
  if (member.profileStatus === 'loading')
    return (
      <MemberSkeleton
        username={member.username ?? member.name}
        testID={`member-skeleton-${member.id}`}
      />
    );
  return (
    <UserIdentityButton
      accessibilityLabel={`Miembro ${member.name}`}
      avatarLabel={member.initials}
      avatarColor={member.color}
      avatarUri={member.photo}
      avatarCrop={member.avatarCrop}
      stateColor={getMemberStateColor(member, presence)}
      name={member.name}
      nameAccessory={
        ownerUsername && member.username === ownerUsername ? (
          <OwnerBadge testID={`member-owner-${member.id}`} />
        ) : undefined
      }
      status={
        member.profileStatus === 'error'
          ? 'Perfil no disponible'
          : member.statusText?.trim() || getMemberStateLabel(member, presence)
      }
      secondaryStatus={
        presentedState(member.state, presence) === 'do-not-disturb' &&
        member.statusText?.trim()
          ? 'No molestar'
          : undefined
      }
      onPress={onSelectMember ? () => onSelectMember(member.id) : undefined}
      selected={member.id === selectedMemberId}
      style={styles.memberRow}
      avatarContainerTestID={`member-avatar-${member.id}`}
      avatarTestID={`member-avatar-image-${member.id}`}
      indicatorTestID={`member-state-${member.id}`}
      statusTestID={`member-status-${member.id}`}
    />
  );
}

const styles = StyleSheet.create({
  column: {
    width: 240,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.card,
  },
  columnCompact: {
    width: undefined,
    flexGrow: 1,
    flexShrink: 1,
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
  list: {
    paddingVertical: spacing.md,
    gap: spacing.md,
  },
  search: {
    margin: spacing.sm,
  },
  memberScroll: {
    flex: 1,
    minHeight: 0,
  },
  empty: {
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.md,
  },
  emptyTitle: {
    fontWeight: '600',
  },
  emptyDescription: {
    textAlign: 'center',
  },
  section: {
    paddingHorizontal: spacing.sm,
    gap: spacing.xs,
  },
  sectionLabel: {
    paddingHorizontal: spacing.sm,
  },
  roleLabel: {
    paddingHorizontal: spacing.sm,
  },
  memberRow: {
    paddingHorizontal: spacing.sm,
  },
});
