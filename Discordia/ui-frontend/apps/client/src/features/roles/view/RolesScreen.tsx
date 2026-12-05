import {useCallback, useEffect, useState, useMemo} from 'react';
import {Pressable, StyleSheet, View, TextInput} from 'react-native';

import {
  CustomScroll,
  Icon,
  SecondaryButton,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {
  CreateRoleInput,
  UpdateRoleInput,
  RoleRepository,
} from '../model/RoleRepository';
import type {Role} from '../model/RoleModel';
import {useRolesViewModel} from '../viewmodel/useRolesViewModel';
import {RoleFormModal} from './components/RoleFormModal';
import {RoleMembersModal} from './components/RoleMembersModal';

/**
 * Administración de los roles locales del servidor: alta, edición, borrado y
 * asignación a miembros.
 *
 * Los errores los lleva el ViewModel y las confirmaciones salen por
 * `useToast`, igual que en el resto de la app.
 */
export function RolesScreen({
  serverId,
  repository,
}: {
  serverId: string;
  repository: RoleRepository;
}) {
  const viewModel = useRolesViewModel(repository, serverId);
  const {showToast} = useToast();
  const {submitError, clearSubmitError} = viewModel;

  // Los errores de mutación los lleva el ViewModel: se anuncian por toast,
  // igual que las confirmaciones, y se limpian al descartarlo para que un
  // reintento con el mismo mensaje vuelva a avisar.
  useEffect(() => {
    if (submitError) {
      showToast({
        message: submitError,
        testID: 'roles-error',
        onDismiss: clearSubmitError,
      });
    }
  }, [clearSubmitError, showToast, submitError]);

  const [formRole, setFormRole] = useState<Role | null>(null);
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [membersRole, setMembersRole] = useState<Role | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');

  const filteredRoles = useMemo(
    () =>
      viewModel.roles.filter(role =>
        role.name.toLowerCase().includes(searchQuery.toLowerCase()),
      ),
    [viewModel.roles, searchQuery],
  );

  const closeForm = useCallback(() => {
    setIsFormOpen(false);
    setFormRole(null);
  }, []);

  /**
   * Envuelve una mutación para que el formulario y los botones queden
   * deshabilitados mientras corre y para avisar por toast cuando termina bien.
   */
  const run = useCallback(
    async (mutate: () => Promise<boolean>, message: string, testID: string) => {
      setIsSubmitting(true);
      try {
        const ok = await mutate();
        if (ok) {
          showToast({tone: 'success', message, testID});
        }
        return ok;
      } finally {
        setIsSubmitting(false);
      }
    },
    [showToast],
  );

  const handleCreate = useCallback(
    (input: CreateRoleInput) =>
      run(
        () => viewModel.createRole(input),
        '¡Rol creado correctamente!',
        'create-role-success-toast',
      ),
    [run, viewModel],
  );

  const handleUpdate = useCallback(
    (roleId: number, input: UpdateRoleInput) =>
      run(
        async () => {
          const updated = await viewModel.updateRole(roleId, input);
          if (updated) {
            closeForm();
          }
          return updated;
        },
        '¡Rol actualizado correctamente!',
        'edit-role-success-toast',
      ),
    [closeForm, run, viewModel],
  );

  const handleDelete = useCallback(
    (role: Role) =>
      run(
        async () => {
          const deleted = await viewModel.deleteRole(role.roleId);
          if (deleted) {
            setMembersRole(current =>
              current?.roleId === role.roleId ? null : current,
            );
          }
          return deleted;
        },
        '¡Rol eliminado correctamente!',
        'delete-role-success-toast',
      ),
    [run, viewModel],
  );

  const handleAssign = useCallback(
    (username: string, roleId: number) =>
      run(
        () => viewModel.assignRole(username, roleId),
        `Rol asignado a ${username}.`,
        'assign-role-success-toast',
      ),
    [run, viewModel],
  );

  const handleRemove = useCallback(
    (username: string, roleId: number) =>
      run(
        () => viewModel.removeRole(username, roleId),
        `Rol quitado a ${username}.`,
        'remove-role-success-toast',
      ),
    [run, viewModel],
  );

  return (
    <View style={styles.screen} testID="roles-screen">
      <View style={styles.headerActions}>
        <SecondaryButton
          title="Crear rol"
          onPress={() => {
            setFormRole(null);
            setIsFormOpen(true);
          }}
          testID="open-create-role-button"
        />
      </View>

      <TextInput
        style={styles.searchInput}
        placeholder="Buscar roles…"
        value={searchQuery}
        onChangeText={setSearchQuery}
        testID="roles-search-input"
        autoCapitalize="none"
        autoCorrect={false}
      />

      <CustomScroll
        testID="role-list"
        style={styles.scroll}
        contentContainerStyle={styles.list}>
        {viewModel.isLoading ? (
          <View style={styles.loadingContainer}>
            <Text variant="muted" testID="roles-loading">
              Cargando roles…
            </Text>
          </View>
        ) : viewModel.roles.length === 0 ? (
          <View style={styles.emptyContainer}>
            <Icon
              name="groups"
              color={colors.textMuted}
              width={48}
              height={48}
            />
            <Text variant="body" style={styles.emptyTitle}>
              Sin roles
            </Text>
            <Text
              variant="muted"
              style={styles.emptyDescription}
              testID="roles-empty">
              {viewModel.loadFailed
                ? 'No se pudieron cargar los roles del servidor.'
                : 'Este servidor todavía no tiene roles. Creá uno para empezar.'}
            </Text>
          </View>
        ) : (
          filteredRoles.map(role => (
            <RoleRow
              key={role.roleId}
              role={role}
              onEdit={() => {
                setFormRole(role);
                setIsFormOpen(true);
              }}
              onManageMembers={() => setMembersRole(role)}
              onDelete={() => void handleDelete(role)}
            />
          ))
        )}
      </CustomScroll>

      {isFormOpen ? (
        <RoleFormModal
          role={formRole}
          isSubmitting={isSubmitting}
          onCreate={handleCreate}
          onUpdate={handleUpdate}
          onCancel={closeForm}
        />
      ) : null}

      {membersRole ? (
        <RoleMembersModal
          role={membersRole}
          repository={repository}
          serverId={serverId}
          isSubmitting={isSubmitting}
          onAssign={handleAssign}
          onRemove={handleRemove}
          onClose={() => setMembersRole(null)}
        />
      ) : null}
    </View>
  );
}

function RoleRow({
  role,
  onEdit,
  onManageMembers,
  onDelete,
}: {
  role: Role;
  onEdit: () => void;
  onManageMembers: () => void;
  onDelete: () => void;
}) {
  // @everyone está fijo en posición 0: no se puede eliminar ni gestionar sus miembros,
  // porque lo tiene todo el mundo apenas entra al servidor.
  const isEveryone = role.position === 0;

  return (
    <View style={styles.row} testID={`role-row-${role.roleId}`}>
      <View style={[styles.colorIndicator, {backgroundColor: role.color}]} />
      <View style={styles.rowMain}>
        <View style={styles.rowText}>
          <Text variant="body" numberOfLines={1} style={styles.roleName}>
            {role.name}
          </Text>
          {!isEveryone && (
            <Text
              variant="label"
              testID={`role-position-${role.roleId}`}
              style={styles.rolePosition}>
              {`Posición ${role.position}`}
            </Text>
          )}
        </View>
      </View>

      {!isEveryone && (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Miembros de ${role.name}`}
          style={({pressed}) => [
            styles.rowAction,
            pressed ? styles.rowActionPressed : null,
          ]}
          onPress={onManageMembers}>
          <Icon name="groups" color={colors.textMuted} width={18} height={18} />
        </Pressable>
      )}

      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`Editar ${role.name}`}
        style={({pressed}) => [
          styles.rowAction,
          pressed ? styles.rowActionPressed : null,
        ]}
        onPress={onEdit}>
        <Icon name="edit" color={colors.textMuted} width={18} height={18} />
      </Pressable>

      {!isEveryone && (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={`Eliminar ${role.name}`}
          style={({pressed}) => [
            styles.rowAction,
            styles.rowActionDanger,
            pressed ? styles.rowActionPressed : null,
          ]}
          onPress={onDelete}>
          <Icon name="delete" color={colors.danger} width={18} height={18} />
        </Pressable>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  screen: {
    flex: 1,
    backgroundColor: colors.background,
  },
  headerActions: {
    paddingHorizontal: spacing.md,
    paddingBottom: spacing.sm,
  },
  scroll: {
    flex: 1,
    minHeight: 0,
  },
  list: {
    paddingHorizontal: spacing.md,
    paddingBottom: spacing.xl,
    gap: spacing.sm,
  },
  loadingContainer: {
    alignItems: 'center',
    paddingVertical: spacing.xl * 2,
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
    maxWidth: 280,
  },
  row: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: minTouchTarget,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: colors.card,
  },
  colorIndicator: {
    width: 4,
    height: '100%',
    borderTopLeftRadius: radii.sm,
    borderBottomLeftRadius: radii.sm,
  },
  rowMain: {
    flex: 1,
    minWidth: 0,
  },
  rowText: {
    gap: 2,
  },
  roleName: {
    color: colors.textPrimary,
  },
  rolePosition: {
    color: colors.textMuted,
  },
  rowAction: {
    width: minTouchTarget,
    height: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  rowActionDanger: {
    backgroundColor: colors.dangerSurface,
  },
  rowActionPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  searchInput: {
    marginBottom: spacing.md,
    backgroundColor: colors.input,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.divider,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    color: colors.textPrimary,
    fontSize: 15,
  },
});
