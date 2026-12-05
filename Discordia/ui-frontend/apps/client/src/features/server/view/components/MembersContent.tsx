import {applyOwnProfileSummary} from '../../../../shared/profile/applyOwnProfileSummary';
import {usePresenceStatuses} from '../../../../shared/realtime/RealtimeProvider';
import {useServerMembers} from '../../viewmodel/useServerMembers';
import {MemberSkeleton} from '../MemberSkeleton';
import {
  useCachedOwnProfile,
  usePublicProfileSummaries,
  usePublicProfileStatuses,
} from '../../../../shared/profile/ProfileProvider';
import {applyPublicProfileSummary} from '../../../../shared/profile/applyPublicProfileSummary';
import {useCallback, useEffect, useMemo, useState} from 'react';
import {Pressable, StyleSheet, TextInput, View} from 'react-native';
import type {TextStyle} from 'react-native';

import {
  CustomScroll,
  SecondaryButton,
  Icon,
  InputPlaceholder,
  Popover,
  Text,
  colors,
  spacing,
  radii,
  useToast,
  StateAvatar,
} from '@discordia/design-system';

import type {ServerDetail, ServerMember} from '../../model/ServerModel';
import {grantsPermission} from '../../model/ServerModel';
import type {ServerRepository} from '../../model/ServerRepository';
import {useMemberModerationViewModel} from '../../viewmodel/useMemberModerationViewModel';
import {useMuteMemberViewModel} from '../../viewmodel/useMuteMemberViewModel';
import {useReportModal} from '../../viewmodel/useReportModal';
import {MemberModerationModal} from './MemberModerationModal';
import {MuteMemberModal} from './MuteMemberModal';
import {ReportModal} from './ReportModal';
import {formatShortDate} from '../../../../shared/format/memberSince';
import {useIsCompactLayout} from '../../../../shared/layout/useIsCompactLayout';
import {getMemberStateColor} from '../../../../shared/utils/memberState';

import {OwnerBadge} from './OwnerBadge';
import type {OwnershipTransferRepository} from '../../../transferOwnership/model/OwnershipTransferRepository';
import {TransferOwnershipConfirmModal} from '../../../transferOwnership/view/TransferOwnershipConfirmModal';
import {useOwnershipTransferViewModel} from '../../../transferOwnership/viewmodel/useOwnershipTransferViewModel';
import type {Role} from '../../../roles/model/RoleModel';

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

type MembersContentProps = {
  server: ServerDetail;
  repository: ServerRepository;
  /** Username de la sesión actual. En esa fila no se ofrece el menú de moderación. */
  currentUsername?: string | null;
  /** Roles del servidor con su posición y permisos. */
  roles: Role[];
  transferRepository?: OwnershipTransferRepository | null;
  testID?: string;
};

export function MembersContent({
  server,
  repository,
  currentUsername,
  roles,
  transferRepository,
  testID,
}: MembersContentProps) {
  const isCompact = useIsCompactLayout();
  const {
    currentMember: ownMembership,
    members: loadedMembers,
    setMembers,
    isLoading,
    error,
    memberWindow,
    loadingMemberWindow,
    loadMemberWindow,
  } = useServerMembers(repository, server.id);
  const usernames = loadedMembers.map(member => member.username);
  const summaries = usePublicProfileSummaries(usernames, false);
  const ownProfile = useCachedOwnProfile();
  const statuses = usePublicProfileStatuses(usernames);
  const members = useMemo(
    () =>
      loadedMembers.map(member => {
        const username = member.username?.toLowerCase();
        const displayed = applyOwnProfileSummary(
          applyPublicProfileSummary(
            member,
            username ? summaries[username] : null,
          ),
          ownProfile,
        );
        return displayed.profileStatus === 'loading' &&
          username &&
          statuses[username] === 'error'
          ? {...displayed, profileStatus: 'error' as const}
          : displayed;
      }),
    [loadedMembers, summaries, statuses, ownProfile],
  );
  const [openMenuFor, setOpenMenuFor] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchFocused, setSearchFocused] = useState(false);
  const [mutedUsernames, setMutedUsernames] = useState<ReadonlySet<string>>(
    new Set(),
  );

  const {showToast} = useToast();

  const isOwner =
    Boolean(currentUsername) && server.ownerUsername === currentUsername;

  /**
   * La fila del propio usuario: de ahí salen los roles que tiene asignados y, con ellos, su
   * posición en la jerarquía y sus permisos de moderación.
   */
  const currentMember = useMemo(
    () =>
      ownMembership ??
      members.find(member => member.username === currentUsername) ??
      null,
    [currentUsername, members, ownMembership],
  );

  const transfer = useOwnershipTransferViewModel(
    isOwner ? (transferRepository ?? null) : null,
    server.id,
  );
  const report = useReportModal({serverId: server.id, repository});
  const {open: openReport} = report;
  const {clearError: clearTransferError, confirmTransfer} = transfer;

  useEffect(() => {
    if (transfer.error) {
      showToast({
        message: transfer.error,
        testID: 'transfer-ownership-error',
        onDismiss: clearTransferError,
      });
    }
  }, [clearTransferError, showToast, transfer.error]);

  const handleConfirmTransfer = useCallback(async () => {
    const requested = await confirmTransfer();
    if (requested) {
      showToast({
        tone: 'success',
        message: `Le enviamos la solicitud a @${requested.toUsername}. Seguís siendo el propietario hasta que la acepte.`,
        testID: 'transfer-ownership-success',
      });
    }
  }, [confirmTransfer, showToast]);

  const removeMember = useCallback(
    (member: ServerMember) => {
      setMembers(current => current.filter(item => item.id !== member.id));
    },
    [setMembers],
  );

  const openReportMember = useCallback(
    (member: ServerMember) => {
      if (!member.username) return;
      openReport({
        targetType: 'user',
        targetRef: member.username,
        label: `@${member.username}`,
      });
    },
    [openReport],
  );

  const {
    pending,
    isSubmitting,
    error: moderationError,
    open: openModeration,
    close: closeModeration,
    clearError: clearModerationError,
    confirm: confirmModeration,
    canModerate,
    hasPermission,
  } = useMemberModerationViewModel({
    serverId: server.id,
    repository,
    onModerated: removeMember,
    roles,
    myPermissions: server.myPermissions,
    currentMember,
    currentUsername,
    isOwner,
  });

  const canMute =
    isOwner || grantsPermission(server.myPermissions, 'mute_members');

  // Silencios vigentes: el endpoint exige mute_members, así que solo se pide si
  // quien mira puede silenciar.
  useEffect(() => {
    if (!canMute) {
      return;
    }
    let cancelled = false;
    repository
      .listMutedMembers(server.id)
      .then(mutes => {
        if (!cancelled) {
          setMutedUsernames(new Set(mutes.map(mute => mute.username)));
        }
      })
      .catch(() => {
        // Sin el permiso (o ante un error) se deja la lista vacía.
      });
    return () => {
      cancelled = true;
    };
  }, [canMute, repository, server.id]);

  const mute = useMuteMemberViewModel({
    serverId: server.id,
    repository,
    mutedUsernames,
    onMuted: member => {
      setMutedUsernames(
        current => new Set([...current, member.username ?? '']),
      );
    },
    onUnmuted: member => {
      setMutedUsernames(current => {
        const next = new Set(current);
        next.delete(member.username ?? '');
        return next;
      });
    },
  });

  // Quitar el silencio no abre un modal: su error se anuncia en la pantalla.
  useEffect(() => {
    if (mute.error && !mute.pending) {
      showToast({
        message: mute.error,
        testID: 'mute-member-unmute-error',
        onDismiss: mute.clearError,
      });
    }
  }, [mute.clearError, mute.error, mute.pending, showToast]);

  // Use plain objects via useMemo instead of refs to avoid lint warnings
  const anchorRefsMap = useMemo(() => {
    const map: Record<string, {current: View | null}> = {};
    members.forEach(member => {
      if (!map[member.id]) {
        map[member.id] = {current: null};
      }
    });
    return map;
  }, [members]);

  const setAnchorRef = (memberId: string) => (el: View | null) => {
    if (!anchorRefsMap[memberId]) {
      anchorRefsMap[memberId] = {current: null};
    }
    anchorRefsMap[memberId].current = el;
  };

  const anchorRefs = anchorRefsMap;

  const filteredMembers = useMemo(() => {
    if (!searchQuery.trim()) return members;
    const query = searchQuery.trim().toLowerCase();
    return members.filter(
      member =>
        member.name.toLowerCase().includes(query) ||
        (member.username?.toLowerCase().includes(query) ?? false),
    );
  }, [members, searchQuery]);
  const presence = usePresenceStatuses(
    filteredMembers.map(member => member.username),
  );

  if (isLoading) {
    return (
      <View style={styles.loadingContainer}>
        <Text variant="muted">Cargando miembros…</Text>
      </View>
    );
  }

  if (error && members.length === 0) {
    return (
      <View style={styles.errorContainer}>
        <Icon
          name="errorOutline"
          color={colors.danger}
          width={32}
          height={32}
        />
        <Text variant="muted" style={styles.errorText}>
          No se pudieron cargar los miembros
        </Text>
      </View>
    );
  }

  return (
    <View
      style={[styles.contentInner, isCompact && styles.contentInnerCompact]}
      testID={testID}>
      <CustomScroll
        testID="settings-members-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Miembros
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          {filteredMembers.length} miembro
          {filteredMembers.length !== 1 ? 's' : ''} en este servidor.
        </Text>

        {transfer.pendingTransfer ? (
          <View
            style={styles.transferNotice}
            testID="pending-ownership-transfer">
            <Icon name="person" color={colors.warning} width={18} height={18} />
            <Text variant="muted" style={styles.transferNoticeText}>
              Transferencia de propiedad pendiente a @
              {transfer.pendingTransfer.toUsername}. Esperando su respuesta.
            </Text>
          </View>
        ) : null}

        {memberWindow && memberWindow.offset > 0 ? (
          <SecondaryButton
            title="Mostrar anteriores"
            disabled={loadingMemberWindow}
            onPress={() => {
              void loadMemberWindow?.('backward');
            }}
          />
        ) : null}
        {memberWindow &&
        memberWindow.offset + memberWindow.items.length < memberWindow.total ? (
          <SecondaryButton
            title="Mostrar más"
            disabled={loadingMemberWindow}
            onPress={() => {
              void loadMemberWindow?.('forward');
            }}
          />
        ) : null}
        {/* Search box */}
        <View
          testID="members-search-shell"
          style={[
            styles.searchBox,
            searchFocused ? styles.searchBoxFocused : null,
          ]}>
          <TextInput
            testID="members-search"
            accessibilityLabel="Buscar miembros"
            style={[styles.searchInput, noNativeFocusRing]}
            placeholder="Buscar miembros"
            placeholderTextColor="transparent"
            underlineColorAndroid="transparent"
            value={searchQuery}
            onChangeText={setSearchQuery}
            onFocus={() => setSearchFocused(true)}
            onBlur={() => setSearchFocused(false)}
          />
          {searchQuery ? null : (
            <InputPlaceholder
              text="Buscar miembros"
              style={styles.placeholder}
            />
          )}
        </View>

        {/* Header de columnas solo en escritorio */}
        {!isCompact && (
          <View style={styles.tableHeader}>
            <View style={styles.colAvatar} />
            <View style={styles.colName}>
              <Text variant="label" style={styles.headerLabel}>
                Nombre
              </Text>
            </View>
            <View style={styles.colJoined}>
              <Text variant="label" style={styles.headerLabel}>
                Miembro desde
              </Text>
            </View>
            <View style={styles.colCreated}>
              <Text variant="label" style={styles.headerLabel}>
                Creado desde
              </Text>
            </View>
            <View style={styles.colRoles}>
              <Text variant="label" style={styles.headerLabel}>
                Roles
              </Text>
            </View>
            <View style={styles.colActions} />
          </View>
        )}

        {filteredMembers.length === 0 ? (
          <View style={styles.emptyContainer}>
            <Icon
              name="person"
              color={colors.textMuted}
              width={48}
              height={48}
            />
            <Text variant="body" style={styles.emptyTitle}>
              {searchQuery.trim() ? 'Sin resultados' : 'Sin miembros'}
            </Text>
            <Text variant="muted" style={styles.emptyDescription}>
              {searchQuery.trim()
                ? 'No se encontraron miembros que coincidan con la búsqueda.'
                : 'Este servidor todavía no tiene miembros.'}
            </Text>
          </View>
        ) : (
          <View style={styles.membersList}>
            {filteredMembers.map(member =>
              member.profileStatus === 'loading' && member.username ? (
                <MemberSkeleton
                  key={member.id}
                  username={member.username}
                  testID={`settings-member-skeleton-${member.id}`}
                />
              ) : (
                <View
                  key={member.id}
                  style={[
                    styles.memberRow,
                    isCompact && styles.memberRowCompact,
                  ]}>
                  <StateAvatar
                    label={member.initials}
                    color={member.color}
                    uri={member.photo}
                    crop={member.avatarCrop}
                    size={44}
                    stateColor={getMemberStateColor(
                      member,
                      presence.get(member.username?.toLowerCase() ?? ''),
                    )}
                    testID={`settings-member-avatar-${member.id}`}
                    indicatorTestID={`settings-member-state-${member.id}`}
                  />

                  {isCompact ? (
                    <View style={styles.colInfoCompact}>
                      <View style={styles.memberNameRow}>
                        <Text
                          variant="body"
                          numberOfLines={1}
                          style={styles.memberName}>
                          {member.name}
                        </Text>
                        {member.username &&
                        member.username === server.ownerUsername ? (
                          <OwnerBadge
                            testID={`settings-member-owner-${member.id}`}
                          />
                        ) : null}
                      </View>
                      <Text
                        variant="muted"
                        numberOfLines={1}
                        style={styles.memberUsername}>
                        @{member.username}
                        {member.profileStatus === 'error'
                          ? ' · Perfil no disponible'
                          : ''}
                      </Text>
                      {member.roles && member.roles.length > 0 ? (
                        <Text
                          variant="muted"
                          numberOfLines={1}
                          style={styles.memberRolesCompact}>
                          {member.roles.join(', ')}
                        </Text>
                      ) : null}
                      {member.joinedAt ? (
                        <Text
                          variant="hint"
                          numberOfLines={1}
                          style={styles.memberDateCompact}>
                          {`Miembro desde ${formatShortDate(member.joinedAt)}`}
                        </Text>
                      ) : null}
                    </View>
                  ) : (
                    <>
                      <View style={styles.colName}>
                        <View style={styles.memberNameRow}>
                          <Text
                            variant="body"
                            numberOfLines={1}
                            style={styles.memberName}>
                            {member.name}
                          </Text>
                          {member.username &&
                          member.username === server.ownerUsername ? (
                            <OwnerBadge
                              testID={`settings-member-owner-${member.id}`}
                            />
                          ) : null}
                        </View>
                        <Text
                          variant="muted"
                          numberOfLines={1}
                          style={styles.memberUsername}>
                          @{member.username}
                          {member.profileStatus === 'error'
                            ? ' · Perfil no disponible'
                            : ''}
                        </Text>
                      </View>

                      <View style={styles.colJoined}>
                        <Text variant="body" style={styles.memberDate}>
                          {member.joinedAt
                            ? (formatShortDate(member.joinedAt) ?? '—')
                            : '—'}
                        </Text>
                      </View>

                      <View style={styles.colCreated}>
                        <Text variant="body" style={styles.memberDate}>
                          {member.createdAt
                            ? (formatShortDate(member.createdAt) ?? '—')
                            : '—'}
                        </Text>
                      </View>

                      <View style={styles.colRoles}>
                        <Text variant="muted" style={styles.memberRoles}>
                          {member.roles && member.roles.length > 0
                            ? member.roles.join(', ')
                            : '—'}
                        </Text>
                      </View>
                    </>
                  )}

                  {/* Actions menu: sin disparador en la fila propia (banear/expulsar/transferir y reportar no aplican a uno mismo) */}
                  <View style={styles.colActions}>
                    {(hasModerationActions(
                      member,
                      currentUsername,
                      canModerate,
                      hasPermission,
                      isOwner,
                      canMute,
                    ) ||
                      canReportMember(member, currentUsername)) && (
                      <>
                        <View
                          ref={setAnchorRef(member.id)}
                          style={styles.actionAnchor}>
                          <Pressable
                            accessibilityRole="button"
                            accessibilityLabel={`Acciones para ${member.name}`}
                            onPress={() =>
                              setOpenMenuFor(
                                openMenuFor === member.id ? null : member.id,
                              )
                            }
                            testID={`member-actions-${member.id}`}>
                            <Icon
                              name="moreVert"
                              color={colors.textMuted}
                              width={20}
                              height={20}
                            />
                          </Pressable>
                        </View>
                        <Popover
                          accessibilityLabel={`Cerrar acciones para ${member.name}`}
                          anchorRef={anchorRefs[member.id] ?? {current: null}}
                          onClose={() => setOpenMenuFor(null)}
                          visible={openMenuFor === member.id}
                          placement="bottom"
                          alignment="right"
                          testID={`member-actions-popover-${member.id}`}>
                          <View style={styles.actionsPopover}>
                            {canModerate(member, 'ban') ? (
                              <Pressable
                                accessibilityRole="menuitem"
                                style={({pressed, hovered}) => [
                                  styles.actionItem,
                                  pressed && styles.actionItemPressed,
                                  hovered && styles.actionItemHovered,
                                ]}
                                onPress={() => {
                                  setOpenMenuFor(null);
                                  openModeration('ban', member);
                                }}>
                                <Text
                                  variant="body"
                                  style={styles.actionItemText}>
                                  Banear
                                </Text>
                              </Pressable>
                            ) : null}
                            {canModerate(member, 'kick') ? (
                              <Pressable
                                accessibilityRole="menuitem"
                                style={({pressed, hovered}) => [
                                  styles.actionItem,
                                  pressed && styles.actionItemPressed,
                                  hovered && styles.actionItemHovered,
                                ]}
                                onPress={() => {
                                  setOpenMenuFor(null);
                                  openModeration('kick', member);
                                }}>
                                <Text
                                  variant="body"
                                  style={styles.actionItemText}>
                                  Expulsar
                                </Text>
                              </Pressable>
                            ) : null}
                            {canMute && (
                              <Pressable
                                accessibilityRole="menuitem"
                                style={({pressed, hovered}) => [
                                  styles.actionItem,
                                  pressed && styles.actionItemPressed,
                                  hovered && styles.actionItemHovered,
                                ]}
                                onPress={() => {
                                  setOpenMenuFor(null);
                                  if (mute.isMuted(member)) {
                                    void mute.unmute(member);
                                  } else {
                                    mute.openMute(member);
                                  }
                                }}>
                                <Text
                                  variant="body"
                                  style={styles.actionItemText}>
                                  {mute.isMuted(member)
                                    ? 'Quitar silencio'
                                    : 'Silenciar'}
                                </Text>
                              </Pressable>
                            )}
                            {transfer.canTransfer &&
                            member.username &&
                            member.username !== currentUsername ? (
                              <Pressable
                                accessibilityRole="menuitem"
                                accessibilityState={{
                                  disabled: Boolean(transfer.pendingTransfer),
                                }}
                                disabled={Boolean(transfer.pendingTransfer)}
                                testID={`transfer-ownership-${member.id}`}
                                style={({pressed, hovered}) => [
                                  styles.actionItem,
                                  pressed && styles.actionItemPressed,
                                  hovered && styles.actionItemHovered,
                                  transfer.pendingTransfer
                                    ? styles.actionItemDisabled
                                    : null,
                                ]}
                                onPress={() => {
                                  setOpenMenuFor(null);
                                  transfer.startTransfer({
                                    username: member.username!,
                                    name: member.name,
                                  });
                                }}>
                                <Text
                                  variant="body"
                                  style={styles.actionItemText}>
                                  {transfer.pendingTransfer
                                    ? 'Transferencia pendiente'
                                    : 'Transferir propiedad'}
                                </Text>
                              </Pressable>
                            ) : null}
                            {canReportMember(member, currentUsername) ? (
                              <Pressable
                                accessibilityRole="menuitem"
                                testID={`report-member-${member.id}`}
                                style={({pressed, hovered}) => [
                                  styles.actionItem,
                                  pressed && styles.actionItemPressed,
                                  hovered && styles.actionItemHovered,
                                ]}
                                onPress={() => {
                                  setOpenMenuFor(null);
                                  openReportMember(member);
                                }}>
                                <Text
                                  variant="body"
                                  style={styles.actionItemText}>
                                  Reportar
                                </Text>
                              </Pressable>
                            ) : null}
                          </View>
                        </Popover>
                      </>
                    )}
                  </View>
                </View>
              ),
            )}
          </View>
        )}
      </CustomScroll>

      {transfer.candidate ? (
        <TransferOwnershipConfirmModal
          serverName={server.name}
          targetName={transfer.candidate.name}
          targetUsername={transfer.candidate.username}
          isSubmitting={transfer.isSubmitting}
          onCancel={transfer.cancelTransfer}
          onConfirm={() => void handleConfirmTransfer()}
        />
      ) : null}

      {pending ? (
        <MemberModerationModal
          action={pending.action}
          member={pending.member}
          error={moderationError}
          isSubmitting={isSubmitting}
          onConfirm={reason => void confirmModeration(reason)}
          onCancel={closeModeration}
          onErrorDismiss={clearModerationError}
          requireReason
        />
      ) : null}

      {mute.pending ? (
        <MuteMemberModal
          member={mute.pending}
          error={mute.error}
          isSubmitting={mute.isSubmitting}
          onConfirm={(durationSeconds, reason) =>
            void mute.confirmMute(durationSeconds, reason)
          }
          onCancel={mute.closeMute}
          onErrorDismiss={mute.clearError}
        />
      ) : null}

      <ReportModal
        target={report.target}
        reason={report.reason}
        onChangeReason={report.setReason}
        submitting={report.submitting}
        error={report.error}
        onSubmit={() => {
          void report.submit().then(submitted => {
            if (submitted) {
              showToast({
                tone: 'success',
                message: 'Reporte enviado correctamente',
                testID: 'report-success',
              });
            }
          });
        }}
        onCancel={report.close}
      />
    </View>
  );
}

/**
 * Banear, expulsar y transferir propiedad son acciones sobre *otros* miembros:
 * en la fila de la cuenta actual no se ofrece el menú. Sin `currentUsername`
 * (sesión sin username resuelto) no se puede identificar al propio miembro ni
 * chequear jerarquía, así que el menú queda disponible en todas las filas y el
 * backend valida.
 *
 * CA2 (jerarquía) y CA3 (permisos): si el miembro tiene un rol igual o
 * superior al del usuario actual, o si este no tiene permisos de moderación,
 * tampoco se ofrece el menú. El propietario del servidor siempre puede: su
 * jerarquía es la del dueño, no la de sus roles.
 */
function hasModerationActions(
  member: ServerMember,
  currentUsername: string | null | undefined,
  canModerate: (member: ServerMember, action: 'kick' | 'ban') => boolean,
  hasPermission: (action: 'kick' | 'ban') => boolean,
  isOwner: boolean,
  canMute: boolean,
): boolean {
  if (!currentUsername) {
    return member.username !== currentUsername;
  }
  if (member.username === currentUsername) {
    return false;
  }
  if (isOwner) {
    return true;
  }
  // Si no tenés ninguno de los permisos, no hay nada que ofrecer.
  if (!hasPermission('kick') && !hasPermission('ban') && !canMute) {
    return false;
  }
  // Si podés moderar en alguna de las acciones, mostramos el menú.
  return canModerate(member, 'kick') || canModerate(member, 'ban') || canMute;
}

/**
 * Reportar a otro miembro: disponible para cualquiera salvo sobre sí mismo.
 * Sin `currentUsername` (sesión sin username resuelto) se ofrece en todas las
 * filas y el backend valida el auto-reporte.
 */
function canReportMember(
  member: ServerMember,
  currentUsername: string | null | undefined,
): boolean {
  return member.username !== currentUsername;
}

const styles = StyleSheet.create({
  transferNoticeText: {
    flex: 1,
    lineHeight: 20,
  },
  transferNotice: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    marginBottom: spacing.lg,
    padding: spacing.md,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.warning,
    backgroundColor: colors.card,
  },
  actionItemDisabled: {
    opacity: 0.5,
  },
  memberNameRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minWidth: 0,
  },
  contentInner: {
    flex: 1,
    width: '100%',
    padding: spacing.lg,
  },
  contentInnerCompact: {
    padding: spacing.md,
  },
  scroll: {
    flex: 1,
  },
  scrollContent: {
    flexGrow: 1,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  searchBox: {
    marginBottom: spacing.lg,
    paddingHorizontal: spacing.sm,
    paddingVertical: 6,
    backgroundColor: colors.input,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  searchBoxFocused: {
    borderColor: colors.accent,
  },
  searchInput: {
    minWidth: 0,
    borderWidth: 0,
    borderColor: 'transparent',
    outlineWidth: 0,
    outlineColor: 'transparent',
    padding: 0,
    backgroundColor: 'transparent',
    color: colors.textPrimary,
    fontSize: 13,
  },
  placeholder: {
    left: spacing.sm,
    right: spacing.sm,
    top: 6,
    fontSize: 13,
  },
  loadingContainer: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  errorContainer: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
  },
  errorText: {
    textAlign: 'center',
    maxWidth: 280,
  },
  emptyContainer: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
  },
  emptyTitle: {
    color: colors.textPrimary,
  },
  emptyDescription: {
    textAlign: 'center',
    maxWidth: 280,
  },
  tableHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
    marginBottom: spacing.xs,
  },
  colAvatar: {
    width: 44,
  },
  // Ancho ceñido a lo que el backend admite: alias y username son de 22
  // caracteres como máximo (ver `USER_ALIAS_MAX_LENGTH` y
  // `USERNAME_MAX_LENGTH`), así que la columna no necesita crecer con la tabla.
  colName: {
    width: 200,
    minWidth: 0,
    paddingHorizontal: spacing.xs,
  },
  colJoined: {
    width: 92,
    paddingHorizontal: spacing.xs,
    alignItems: 'flex-end',
  },
  colCreated: {
    width: 92,
    paddingHorizontal: spacing.xs,
    alignItems: 'flex-end',
  },
  // La columna de roles toma el espacio que sobra: sus textos son variable
  // (lista de roles) y alineados a la derecha, el hueco queda como separador.
  colRoles: {
    flex: 1,
    minWidth: 0,
    paddingHorizontal: spacing.xs,
    alignItems: 'flex-end',
  },
  colActions: {
    width: 40,
    alignItems: 'flex-end',
  },
  headerLabel: {
    color: colors.textMuted,
    fontSize: 11,
    fontWeight: '600',
    textTransform: 'uppercase',
  },
  membersList: {
    gap: spacing.xs,
  },
  memberRow: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.md,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  memberRowCompact: {
    paddingHorizontal: spacing.sm,
  },
  colInfoCompact: {
    flex: 1,
    minWidth: 0,
    paddingHorizontal: spacing.sm,
    gap: 2,
  },
  memberRolesCompact: {
    fontSize: 12,
    color: colors.textMuted,
  },
  memberDateCompact: {
    fontSize: 11,
    color: colors.textMuted,
  },
  memberName: {
    flexShrink: 1,
    color: colors.textPrimary,
  },
  memberUsername: {
    fontSize: 12,
  },
  memberDate: {
    fontSize: 12,
    color: colors.textMuted,
    textAlign: 'right',
  },
  memberRoles: {
    fontSize: 12,
    color: colors.textMuted,
    textAlign: 'right',
  },
  actionAnchor: {
    width: 32,
    height: 32,
    alignItems: 'center',
    justifyContent: 'center',
  },
  actionsPopover: {
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.md,
    padding: spacing.xs,
    gap: spacing.xs,
    minWidth: 160,
  },
  actionItem: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.sm,
    paddingHorizontal: spacing.md,
    borderRadius: radii.sm,
  },
  actionItemPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  actionItemHovered: {
    backgroundColor: colors.iconButtonHover,
  },
  actionItemText: {
    color: colors.danger,
    fontWeight: '600',
  },
});
