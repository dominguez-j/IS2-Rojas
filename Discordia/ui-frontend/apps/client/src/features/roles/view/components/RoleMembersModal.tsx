import {useCallback, useEffect, useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';
import Animated from 'react-native-reanimated';

import {
  CustomScroll,
  FormModal,
  Icon,
  SecondaryButton,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
  shadows,
} from '@discordia/design-system';

import type {Role} from '../../model/RoleModel';
import type {RoleRepository} from '../../model/RoleRepository';

const LOAD_ERROR =
  'No se pudieron cargar los miembros del servidor. Intentá nuevamente.';

/**
 * Componente toggle simple para asignar/quitar rol.
 * Usa el color del rol cuando está activo.
 */
function RoleToggle({
  isActive,
  onPress,
  disabled,
  activeColor,
  testID,
}: {
  isActive: boolean;
  onPress: () => void;
  disabled: boolean;
  activeColor: string;
  testID: string;
}) {
  return (
    <Pressable
      accessibilityRole="switch"
      aria-checked={isActive}
      accessibilityLabel={isActive ? 'Quitar rol' : 'Asignar rol'}
      onPress={onPress}
      disabled={disabled}
      style={({pressed}) => [
        styles.toggle,
        isActive ? styles.toggleActive : styles.toggleInactive,
        pressed && !disabled ? styles.togglePressed : null,
        disabled ? styles.toggleDisabled : null,
      ]}
      testID={testID}>
      <Animated.View
        style={[
          styles.toggleThumb,
          isActive ? styles.toggleThumbActive : styles.toggleThumbInactive,
        ]}>
        {isActive && (
          <Icon
            name="checkCircle"
            color={colors.textPrimary}
            width={14}
            height={14}
          />
        )}
      </Animated.View>
    </Pressable>
  );
}

/**
 * Avatar simple para miembro (usa iniciales ya que no tenemos foto).
 */
/** Colores de las iniciales de cada miembro, elegidos por la primera letra del username. */
const INITIALS_PALETTE = [
  '#5B6EF5',
  '#10B981',
  '#F59E0B',
  '#EF4444',
  '#8B5CF6',
  '#EC4899',
];

function MemberAvatar({username}: {username: string}) {
  const initials = username
    .split(' ')
    .map(p => p[0])
    .join('')
    .toUpperCase()
    .slice(0, 2);
  const colorIndex = username.charCodeAt(0) % INITIALS_PALETTE.length;
  const bgColor = INITIALS_PALETTE[colorIndex];

  return (
    <View style={[styles.avatar, {backgroundColor: bgColor}]}>
      <Text variant="label" style={styles.avatarText}>
        {initials}
      </Text>
    </View>
  );
}

/**
 * Los dos listados que define el modal: todos los miembros del servidor y los
 * que tienen ese rol. Se piden juntos porque la pantalla necesita de los dos
 * para dibujar el botón de cada miembro.
 */
function fetchRoleMembers(
  repository: RoleRepository,
  serverId: string,
  roleId: number,
) {
  return Promise.all([
    repository.listMembers(serverId),
    repository.listMembers(serverId, roleId),
  ]).then(([members, assigned]) => ({members, assigned}));
}

/**
 * Miembros del servidor con el rol asignado, y la acción para asignarlo o
 * quitarlo.
 *
 * El botón de cada miembro se deduce por diferencia contra
 * `GET /members?roleId=`, no preguntando si cada miembro lo tiene.
 */
export function RoleMembersModal({
  role,
  repository,
  serverId,
  isSubmitting,
  onAssign,
  onRemove,
  onClose,
}: {
  role: Role;
  repository: RoleRepository;
  serverId: string;
  isSubmitting: boolean;
  onAssign: (username: string, roleId: number) => Promise<boolean>;
  onRemove: (username: string, roleId: number) => Promise<boolean>;
  onClose: () => void;
}) {
  const [members, setMembers] = useState<string[]>([]);
  const [assigned, setAssigned] = useState<string[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;

    (async () => {
      try {
        const result = await fetchRoleMembers(
          repository,
          serverId,
          role.roleId,
        );
        if (cancelled) return;
        setMembers(result.members);
        setAssigned(result.assigned);
        setLoadError(null);
      } catch {
        if (cancelled) return;
        setMembers([]);
        setAssigned([]);
        setLoadError(LOAD_ERROR);
      }
      if (!cancelled) setIsLoading(false);
    })();

    return () => {
      cancelled = true;
    };
  }, [repository, role.roleId, serverId]);

  const retry = useCallback(() => {
    setIsLoading(true);
    (async () => {
      try {
        const result = await fetchRoleMembers(
          repository,
          serverId,
          role.roleId,
        );
        setMembers(result.members);
        setAssigned(result.assigned);
        setLoadError(null);
      } catch {
        setMembers([]);
        setAssigned([]);
        setLoadError(LOAD_ERROR);
      }
      setIsLoading(false);
    })();
  }, [repository, role.roleId, serverId]);

  const hasRole = useCallback(
    (username: string) => assigned.includes(username),
    [assigned],
  );

  const toggle = useCallback(
    async (username: string) => {
      const wasAssigned = hasRole(username);
      const ok = wasAssigned
        ? await onRemove(username, role.roleId)
        : await onAssign(username, role.roleId);

      if (!ok) {
        return;
      }
      setAssigned(current =>
        wasAssigned
          ? current.filter(item => item !== username)
          : [...current, username],
      );
    },
    [hasRole, onAssign, onRemove, role.roleId],
  );

  return (
    <FormModal
      closeLabel="Cerrar miembros del rol"
      onClose={onClose}
      testID="role-members-modal">
      <View style={styles.wrapper}>
        <View style={styles.header}>
          <RoleColorDot color={role.color} />
          <Text variant="title" numberOfLines={1} style={styles.headerText}>
            {role.name}
          </Text>
        </View>
        <Text variant="subtitle" style={styles.subtitle}>
          Asigná o quitá este rol a los miembros del servidor.
        </Text>

        {isLoading ? (
          <View style={styles.loadingContainer}>
            <Text variant="muted" testID="role-members-loading">
              Cargando miembros…
            </Text>
          </View>
        ) : loadError ? (
          <View style={styles.errorContainer}>
            <Icon
              name="errorOutline"
              color={colors.danger}
              width={32}
              height={32}
            />
            <Text
              variant="muted"
              style={styles.errorText}
              testID="role-members-error">
              {loadError}
            </Text>
            <SecondaryButton
              title="Reintentar"
              onPress={retry}
              testID="role-members-retry"
            />
          </View>
        ) : members.length === 0 ? (
          <View style={styles.emptyContainer}>
            <Icon
              name="person"
              color={colors.textMuted}
              width={48}
              height={48}
            />
            <Text variant="body" style={styles.emptyTitle}>
              Sin miembros
            </Text>
            <Text
              variant="muted"
              style={styles.emptyDescription}
              testID="role-members-empty">
              Este servidor todavía no tiene miembros.
            </Text>
          </View>
        ) : (
          <CustomScroll
            testID="role-members-list"
            style={styles.scroll}
            contentSized
            contentContainerStyle={styles.scrollContent}>
            {members.map(member => (
              <View key={member} style={styles.row}>
                <MemberAvatar username={member} />
                <Text variant="body" numberOfLines={1} style={styles.rowText}>
                  {member}
                </Text>
                {hasRole(member) ? (
                  <View style={styles.assignedBadge}>
                    <Icon
                      name="checkCircle"
                      color={role.color}
                      width={16}
                      height={16}
                    />
                    <Text variant="label" style={styles.assignedText}>
                      Asignado
                    </Text>
                  </View>
                ) : null}
                <RoleToggle
                  isActive={hasRole(member)}
                  onPress={() => void toggle(member)}
                  disabled={isSubmitting}
                  activeColor={role.color}
                  testID={`toggle-role-${member}`}
                />
              </View>
            ))}
          </CustomScroll>
        )}
      </View>
    </FormModal>
  );
}

/** Punto de color del rol; reutilizado por la fila de la lista de roles. */
export function RoleColorDot({color}: {color: string}) {
  return <View style={[styles.colorDot, {backgroundColor: color}]} />;
}

const styles = StyleSheet.create({
  wrapper: {
    width: '100%',
    gap: spacing.md,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
  },
  headerText: {
    flex: 1,
    minWidth: 0,
  },
  subtitle: {
    lineHeight: 20,
  },
  colorDot: {
    width: 14,
    height: 14,
    borderRadius: 7,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  loadingContainer: {
    alignItems: 'center',
    paddingVertical: spacing.xl,
  },
  errorContainer: {
    alignItems: 'center',
    paddingVertical: spacing.xl,
    gap: spacing.md,
  },
  errorText: {
    textAlign: 'center',
    maxWidth: 280,
  },
  emptyContainer: {
    alignItems: 'center',
    paddingVertical: spacing.xl * 2,
    gap: spacing.md,
  },
  emptyTitle: {
    color: colors.textPrimary,
  },
  emptyDescription: {
    textAlign: 'center',
    maxWidth: 300,
    color: colors.textMuted,
  },
  scroll: {
    flexShrink: 1,
    maxHeight: 320,
  },
  scrollContent: {
    gap: spacing.sm,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: minTouchTarget,
    paddingVertical: spacing.xs,
  },
  avatar: {
    width: 36,
    height: 36,
    borderRadius: 18,
    alignItems: 'center',
    justifyContent: 'center',
  },
  avatarText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  rowText: {
    flex: 1,
    minWidth: 0,
  },
  assignedBadge: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.successSurface,
  },
  assignedText: {
    color: colors.success,
    fontWeight: '600',
  },
  toggle: {
    width: 44,
    height: 26,
    borderRadius: 13,
    padding: 2,
    justifyContent: 'center',
  },
  toggleInactive: {
    backgroundColor: colors.input,
  },
  toggleActive: {
    backgroundColor: colors.accent,
  },
  toggleDisabled: {
    opacity: 0.5,
  },
  togglePressed: {
    opacity: 0.8,
  },
  toggleThumb: {
    width: 22,
    height: 22,
    borderRadius: 11,
    backgroundColor: colors.textPrimary,
    alignItems: 'center',
    justifyContent: 'center',
    boxShadow: shadows.subtle,
    elevation: 2,
  },
  toggleThumbInactive: {
    transform: [{translateX: 0}],
  },
  toggleThumbActive: {
    transform: [{translateX: 18}],
  },
});
