import {useEffect, useState, useCallback, useMemo, useRef} from 'react';
import {Pressable, StyleSheet, View, TextInput, Platform} from 'react-native';
import type {ScrollView, TextStyle} from 'react-native';
import Animated, {useAnimatedStyle} from 'react-native-reanimated';

import {
  Avatar,
  Icon,
  InputPlaceholder,
  Text,
  TextField,
  colors,
  spacing,
  radii,
  Switch,
  CustomScroll,
  useToast,
  shadows,
} from '@discordia/design-system';
import {useIsCompactLayout} from '../../../../shared/layout/useIsCompactLayout';
import {describeApiError} from '../../../../shared/errors/describeApiError';
import {BackButton} from '../../../../shared/components/BackButton';
import {PanelHeader} from '../../../../shared/components/PanelHeader';

import type {ServerDetail, ServerMember} from '../../model/ServerModel';
import type {Role} from '../../../roles/model/RoleModel';
import type {RoleRepository} from '../../../roles/model/RoleRepository';

// Import color picker wrapper (handles web/native differences)
import {ColorPicker} from '../../../../shared/components/ColorPicker';
import {ChannelDragProvider, useChannelDrag} from '../ChannelDragProvider';
import {DragDropSurface} from '../DragDropSurface';
import type {
  CategoryDropPosition,
  ChannelLayoutDragItem,
} from '../../model/ChannelLayout';
import {DEFAULT_ROLE_COLOR} from '../../../roles/model/RoleModel';

type RolesContentProps = {
  server: ServerDetail;
  repository: RoleRepository;
  /** Lista los miembros del servidor con perfil (avatar, alias) para la asignación de roles. */
  listMembers: (serverId: string) => Promise<ServerMember[]>;
  /** Vuelve al panel de ajustes. En compacto la lista lo usa para salir de roles. */
  onExit?: () => void;
  testID?: string;
};

type RoleFormState = {
  name: string;
  color: string;
  position: number;
  permissions: string[];
};

const noNativeFocusRing = {
  outlineStyle: 'none',
} as unknown as TextStyle;

const PERMISSION_LABELS: Record<PermissionKey, string> = {
  view_channels: 'Ver canales',
  send_messages: 'Enviar mensajes',
  add_reactions: 'Agregar reacciones',
  connect: 'Conectarse a voz',
  manage_messages: 'Gestionar mensajes',
  manage_channels: 'Gestionar canales',
  manage_categories: 'Gestionar categorías',
  manage_roles: 'Gestionar roles',
  kick_members: 'Expulsar miembros',
  ban_members: 'Banear miembros',
  mute_members: 'Silenciar miembros',
  view_audit_log: 'Ver registro de auditoría',
  manage_reports: 'Gestionar reportes',
  manage_emojis: 'Gestionar emojis',
  mention_everyone: 'Mencionar a todos (@everyone)',
  administrator: 'Administrador',
};

/** Qué habilita cada permiso, en una línea, debajo de su nombre. */
const PERMISSION_DESCRIPTIONS: Record<PermissionKey, string> = {
  view_channels: 'Ver los canales del servidor y leer sus mensajes.',
  send_messages: 'Escribir mensajes en los canales de texto.',
  add_reactions: 'Reaccionar a los mensajes con emojis.',
  connect: 'Entrar a los canales de voz.',
  manage_messages: 'Borrar mensajes de otros miembros.',
  manage_channels: 'Crear, editar, mover y eliminar canales.',
  manage_categories: 'Crear, editar, mover y eliminar categorías.',
  manage_roles: 'Crear y editar roles por debajo del propio y asignarlos.',
  kick_members: 'Sacar miembros del servidor.',
  ban_members: 'Banear miembros y levantar baneos.',
  mute_members: 'Silenciar miembros por un tiempo.',
  view_audit_log: 'Ver el registro de acciones de moderación.',
  manage_reports: 'Revisar y resolver los reportes del servidor.',
  manage_emojis: 'Subir y eliminar emojis del servidor.',
  mention_everyone: 'Mencionar a todos con @everyone.',
  administrator:
    'Todos los permisos y saltea los de cada canal. Otorgalo con cuidado.',
};

const PERMISSION_CATEGORIES = {
  General: [
    'view_channels',
    'send_messages',
    'add_reactions',
    'manage_messages',
    'mention_everyone',
  ],
  Voz: ['connect'],
  'Canales y categorías': ['manage_channels', 'manage_categories'],
  Miembros: [
    'kick_members',
    'ban_members',
    'mute_members',
    'view_audit_log',
    'manage_reports',
  ],
  Roles: ['manage_roles'],
  Emojis: ['manage_emojis'],
  Avanzado: ['administrator'],
} as const;

type PermissionKey =
  (typeof PERMISSION_CATEGORIES)[keyof typeof PERMISSION_CATEGORIES][number];

/** Clave para identificar @everyone en la lista */
const EVERYONE_POSITION = 0;

/** Permisos fijos de @everyone y tildados por defecto al crear cualquier rol. */
const DEFAULT_ROLE_PERMISSIONS = [
  'view_channels',
  'send_messages',
  'add_reactions',
  'connect',
];
/** @everyone siempre muestra exactamente este set, venga lo que venga del backend. */
const EVERYONE_PERMISSIONS = [
  'view_channels',
  'send_messages',
  'add_reactions',
  'connect',
];

/** Compara conjuntos de permisos sin depender del orden en que se tildaron. */
function samePermissions(a: string[], b: string[]): boolean {
  if (a.length !== b.length) return false;
  const set = new Set(a);
  return b.every(permission => set.has(permission));
}

/** Fila de rol; los que no son @everyone se envuelven en drag & drop. */
function RoleRowWrapper({
  role,
  isEveryone,
  isSelected,
  isSubmitting,
  count,
  onSelect,
  onDrop,
  onKeyboardMove,
}: {
  role: Role;
  isEveryone: boolean;
  isSelected: boolean;
  isSubmitting: boolean;
  count: number;
  onSelect: (role: Role) => void;
  onDrop: (
    item: ChannelLayoutDragItem,
    target: ChannelLayoutDragItem,
    position: CategoryDropPosition,
  ) => void;
  onKeyboardMove: (item: ChannelLayoutDragItem, offset: -1 | 1) => void;
}) {
  const row = (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={role.name}
      accessibilityState={{selected: isSelected}}
      style={({pressed, hovered}) => [
        styles.roleRow,
        isSelected && styles.roleRowSelected,
        pressed && styles.roleRowPressed,
        hovered && styles.roleRowHover,
      ]}
      onPress={() => onSelect(role)}
      disabled={isSubmitting}
      testID={`role-row-${role.roleId}`}>
      {!isEveryone && (
        <View style={styles.dragHandle} testID={`role-drag-${role.roleId}`}>
          <Icon
            name="moreVert"
            color={colors.textMuted}
            width={16}
            height={16}
          />
        </View>
      )}
      <View style={[styles.roleColorDot, {backgroundColor: role.color}]} />
      <View style={styles.roleInfo}>
        <Text variant="body" style={styles.roleName}>
          {role.name}
        </Text>
        <Text variant="label" style={styles.roleCount}>
          {isEveryone
            ? 'Todos los miembros'
            : `${count} ${count === 1 ? 'miembro' : 'miembros'}`}
        </Text>
      </View>
    </Pressable>
  );

  if (isEveryone) return row;

  return (
    <DragDropSurface
      enabled
      dragItem={{type: 'role', id: String(role.roleId)}}
      dropTarget={{type: 'role', id: String(role.roleId)}}
      accepts="role"
      dropIndicatorInset={0}
      dragLabel={`Mover rol ${role.name}. Usá flechas arriba y abajo para reordenar.`}
      onDrop={onDrop}
      onKeyboardMove={onKeyboardMove}>
      {row}
    </DragDropSurface>
  );
}

/** Preview flotante que sigue al dedo durante el drag nativo de roles. */
function RoleDragPreview() {
  const drag = useChannelDrag();
  const translation = drag?.translation;
  const animatedStyle = useAnimatedStyle(() => ({
    transform: [{translateY: translation ? translation.value : 0}],
  }));

  if (!drag?.floating) return null;

  return (
    <Animated.View
      pointerEvents="none"
      testID="role-drag-preview"
      style={[styles.floatingPreview, {top: drag.floating.top}, animatedStyle]}>
      {drag.floating.content}
    </Animated.View>
  );
}

export function RolesContent({
  server,
  repository,
  listMembers,
  onExit,
  testID,
}: RolesContentProps) {
  const isCompact = useIsCompactLayout();
  const [mobileView, setMobileView] = useState<'list' | 'form'>('list');
  const [roles, setRoles] = useState<Role[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selectedRole, setSelectedRole] = useState<Role | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const {showToast} = useToast();
  const [memberCounts, setMemberCounts] = useState<Map<number, number>>(
    new Map(),
  );
  const [members, setMembers] = useState<ServerMember[]>([]);
  const [memberSearch, setMemberSearch] = useState('');

  const [formState, setFormState] = useState<RoleFormState>({
    name: '',
    color: DEFAULT_ROLE_COLOR,
    position: 0,
    permissions: [...DEFAULT_ROLE_PERMISSIONS],
  });

  const [searchQuery, setSearchQuery] = useState('');
  const [searchFocused, setSearchFocused] = useState(false);
  const [draggingRole, setDraggingRole] = useState(false);

  const scrollRef = useRef<ScrollView>(null);
  const viewportRef = useRef<View>(null);
  const containerRef = useRef<View>(null);
  const contentOffsetRef = useRef(0);
  const contentHeightRef = useRef(0);

  // Roles ordenados: @everyone siempre al final, el resto por posición
  const sortedRoles = useMemo(() => {
    const everyone = roles.filter(r => r.position === EVERYONE_POSITION);
    const others = roles
      .filter(r => r.position !== EVERYONE_POSITION)
      .sort((a, b) => a.position - b.position);
    return [...others, ...everyone];
  }, [roles]);

  const filteredRoles = useMemo(
    () =>
      sortedRoles.filter(role =>
        role.name.toLowerCase().includes(searchQuery.toLowerCase()),
      ),
    [sortedRoles, searchQuery],
  );

  // Cargar roles
  useEffect(() => {
    let cancelled = false;

    const loadRoles = async () => {
      try {
        const data = await repository.listRoles(server.id);
        if (cancelled) return;

        setRoles(data);
        setIsLoading(false);

        // Miembros con perfil completo: con ellos se resuelve el conteo por rol y el
        // listado de asignación (avatar, alias y username) sin un pedido por rol.
        const loadedMembers = await listMembers(server.id).catch(
          () => [] as ServerMember[],
        );
        if (cancelled) return;
        setMembers(loadedMembers);

        const counts = new Map<number, number>();
        for (const role of data) {
          counts.set(
            role.roleId,
            loadedMembers.filter(member =>
              (member.roles ?? []).includes(role.name),
            ).length,
          );
        }
        setMemberCounts(counts);
      } catch {
        if (cancelled) return;
        setError('No se pudieron cargar los roles.');
        setIsLoading(false);
      }
    };

    void loadRoles();

    return () => {
      cancelled = true;
    };
  }, [repository, server.id, listMembers]);

  const handleCreate = useCallback(
    async (input: RoleFormState): Promise<boolean> => {
      setIsSubmitting(true);
      try {
        const role = await repository.createRole(server.id, {
          name: input.name,
          color: input.color,
          permissions: input.permissions,
        });
        setRoles(prev => [...prev, role]);
        setIsCreating(false);
        setSelectedRole(role);
        showToast({
          message: 'Rol creado.',
          tone: 'success',
          testID: 'roles-create-success',
        });
        return true;
      } catch (caught) {
        // Antes el error se perdía: handleCreate devolvía false sin avisar, así que
        // un 409 (nombre repetido) no producía feedback alguno.
        showToast({
          message: describeApiError(
            caught,
            'No se pudo crear el rol. Intentá nuevamente.',
          ),
          tone: 'error',
          testID: 'roles-create-error',
        });
        return false;
      } finally {
        setIsSubmitting(false);
      }
    },
    [repository, server.id, showToast],
  );

  // El PATCH lleva solo lo que cambió: si no, mandar nombre y color de @everyone
  // produciría un 409 del backend, que los tiene fijos.
  const handleUpdate = useCallback(
    async (roleId: number, input: RoleFormState): Promise<boolean> => {
      setIsSubmitting(true);
      try {
        const current = selectedRole;
        const updated = await repository.updateRole(server.id, roleId, {
          ...(current && current.name !== input.name ? {name: input.name} : {}),
          ...(current && current.color !== input.color
            ? {color: input.color}
            : {}),
          ...(current && current.position !== input.position
            ? {position: input.position}
            : {}),
          // @everyone tiene permisos fijos: su PATCH nunca los envía.
          ...(current &&
          current.position !== EVERYONE_POSITION &&
          !samePermissions(current.permissions, input.permissions)
            ? {permissions: input.permissions}
            : {}),
        });
        setRoles(prev => prev.map(r => (r.roleId === roleId ? updated : r)));
        setSelectedRole(updated);
        showToast({
          message: 'Rol guardado.',
          tone: 'success',
          testID: 'roles-save-success',
        });
        return true;
      } catch (caught) {
        showToast({
          message: describeApiError(
            caught,
            'No se pudo guardar el rol. Intentá nuevamente.',
          ),
          tone: 'error',
          testID: 'roles-save-error',
        });
        return false;
      } finally {
        setIsSubmitting(false);
      }
    },
    [repository, server.id, selectedRole, showToast],
  );

  const confirmDelete = useCallback(
    async (role: Role): Promise<boolean> => {
      setIsSubmitting(true);
      try {
        await repository.deleteRole(server.id, role.roleId);
        setRoles(prev => prev.filter(r => r.roleId !== role.roleId));
        setMemberCounts(prev => {
          const next = new Map(prev);
          next.delete(role.roleId);
          return next;
        });
        if (selectedRole?.roleId === role.roleId) {
          setSelectedRole(null);
        }
        return true;
      } catch (caught) {
        // Antes el error se perdía: el catch devolvía false sin avisar, así que un 409 (rol por
        // defecto, rol protegido) no producía feedback alguno y el modal se cerraba en silencio.
        showToast({
          message: describeApiError(
            caught,
            'No se pudo eliminar el rol. Intentá nuevamente.',
          ),
          tone: 'error',
          testID: 'roles-delete-error',
        });
        return false;
      } finally {
        setIsSubmitting(false);
      }
    },
    [repository, server.id, selectedRole, showToast],
  );

  const startCreating = useCallback(() => {
    setIsCreating(true);
    setSelectedRole(null);
    setFormState({
      name: '',
      color: DEFAULT_ROLE_COLOR,
      position: roles.length,
      permissions: [...DEFAULT_ROLE_PERMISSIONS],
    });
    if (isCompact) {
      setMobileView('form');
    }
  }, [roles.length, isCompact]);

  const selectRole = useCallback(
    (role: Role) => {
      setIsCreating(false);
      setSelectedRole(role);
      // Al cambiar de rol, la búsqueda de miembros vuelve a empezar.
      setMemberSearch('');
      setFormState({
        name: role.name,
        color: role.color,
        position: role.position,
        // @everyone tiene un set fijo: se muestra siempre igual, aunque el backend devolviera otra cosa.
        permissions:
          role.position === EVERYONE_POSITION
            ? [...EVERYONE_PERMISSIONS]
            : [...role.permissions],
      });
      if (isCompact) {
        setMobileView('form');
      }
    },
    [isCompact],
  );

  const toggleRoleMembership = useCallback(
    async (member: ServerMember) => {
      if (!selectedRole) return;
      const username = member.username;
      if (!username) {
        showToast({
          message: 'No se pudo identificar al miembro.',
          tone: 'error',
          testID: 'role-member-toggle-error',
        });
        return;
      }

      const hasRole = (member.roles ?? []).includes(selectedRole.name);
      const nextRoles = hasRole
        ? member.roles!.filter(name => name !== selectedRole.name)
        : [...(member.roles ?? []), selectedRole.name];

      // Optimista: el switch cambia de inmediato y se revierte si el backend rechaza.
      setMembers(prev =>
        prev.map(item =>
          item.username === username ? {...item, roles: nextRoles} : item,
        ),
      );

      try {
        if (hasRole) {
          await repository.removeRole(server.id, username, selectedRole.roleId);
        } else {
          await repository.assignRole(server.id, username, selectedRole.roleId);
        }
        const delta = hasRole ? -1 : 1;
        setMemberCounts(prev =>
          new Map(prev).set(
            selectedRole.roleId,
            Math.max(0, (prev.get(selectedRole.roleId) ?? 0) + delta),
          ),
        );
      } catch (error) {
        setMembers(prev =>
          prev.map(item =>
            item.username === username
              ? {...item, roles: member.roles ?? []}
              : item,
          ),
        );
        showToast({
          message: describeApiError(error, 'No se pudo actualizar el miembro.'),
          tone: 'error',
          testID: 'role-member-toggle-error',
        });
      }
    },
    [repository, selectedRole, server.id, showToast],
  );

  const handleSubmit = useCallback(async () => {
    if (isCreating && selectedRole === null) {
      await handleCreate(formState);
    } else if (selectedRole) {
      await handleUpdate(selectedRole.roleId, formState);
    }
  }, [isCreating, selectedRole, formState, handleCreate, handleUpdate]);

  const handleBackToList = useCallback(() => {
    setMobileView('list');
  }, []);

  const isEveryoneRole = selectedRole?.position === EVERYONE_POSITION;

  // Reasigna posiciones 1..N a los roles reordenables y persiste las que cambiaron.
  // @everyone queda fijo en posición 0.
  const applyRoleOrder = useCallback(
    async (nextDraggable: Role[]) => {
      const updated = nextDraggable.map((role, index) => ({
        ...role,
        position: index + 1,
      }));
      setRoles(prev =>
        prev.map(role => updated.find(u => u.roleId === role.roleId) ?? role),
      );
      const changed = updated.filter(role => {
        const original = roles.find(r => r.roleId === role.roleId);
        return original && original.position !== role.position;
      });
      try {
        await Promise.all(
          changed.map(role =>
            repository.updateRole(server.id, role.roleId, {
              position: role.position,
            }),
          ),
        );
      } catch {
        // Si falla el guardado, se vuelve a pedir la lista para revertir.
        try {
          setRoles(await repository.listRoles(server.id));
        } catch {
          // Error silencioso: la carga inicial ya maneja el caso de fallo.
        }
      }
    },
    [repository, server.id, roles],
  );

  const handleRoleDrop = useCallback(
    (
      item: ChannelLayoutDragItem,
      target: ChannelLayoutDragItem,
      position: CategoryDropPosition,
    ) => {
      if (item.type !== 'role' || target.type !== 'role') return;
      const draggable = roles
        .filter(r => r.position !== EVERYONE_POSITION)
        .sort((a, b) => a.position - b.position);
      const sourceIndex = draggable.findIndex(
        r => String(r.roleId) === item.id,
      );
      if (sourceIndex < 0) return;
      const next = [...draggable];
      const moved = next.splice(sourceIndex, 1)[0];
      if (!moved) return;
      const targetIndex = next.findIndex(r => String(r.roleId) === target.id);
      if (targetIndex < 0) return;
      next.splice(targetIndex + (position === 'after' ? 1 : 0), 0, moved);
      void applyRoleOrder(next);
    },
    [roles, applyRoleOrder],
  );

  const handleRoleKeyboardMove = useCallback(
    (item: ChannelLayoutDragItem, offset: -1 | 1) => {
      if (item.type !== 'role') return;
      const draggable = roles
        .filter(r => r.position !== EVERYONE_POSITION)
        .sort((a, b) => a.position - b.position);
      const index = draggable.findIndex(r => String(r.roleId) === item.id);
      const target = draggable[index + offset];
      if (index < 0 || !target) return;
      const next = [...draggable];
      const moved = next.splice(index, 1)[0];
      if (!moved) return;
      next.splice(index + offset, 0, moved);
      void applyRoleOrder(next);
    },
    [roles, applyRoleOrder],
  );

  if (isLoading) {
    return (
      <View style={styles.loadingContainer}>
        <Text variant="muted">Cargando roles…</Text>
      </View>
    );
  }

  if (error) {
    return (
      <View style={styles.errorContainer}>
        <Icon
          name="errorOutline"
          color={colors.danger}
          width={32}
          height={32}
        />
        <Text variant="muted" style={styles.errorText}>
          {error}
        </Text>
      </View>
    );
  }

  const rolesListContent = (
    <View
      ref={containerRef}
      style={[
        styles.rolesListContainer,
        isCompact && styles.rolesListContainerMobile,
      ]}>
      {filteredRoles.length === 0 && roles.length > 0 ? (
        <View style={styles.emptyContainer}>
          <Icon name="menu" color={colors.textMuted} width={48} height={48} />
          <Text variant="body" style={styles.emptyTitle}>
            Sin coincidencias
          </Text>
          <Text variant="muted" style={styles.emptyDescription}>
            No se encontraron roles con ese nombre.
          </Text>
        </View>
      ) : roles.length === 0 ? (
        <View style={styles.emptyContainer}>
          <Icon name="groups" color={colors.textMuted} width={48} height={48} />
          <Text variant="body" style={styles.emptyTitle}>
            Sin roles
          </Text>
          <Text variant="muted" style={styles.emptyDescription}>
            Creá tu primer rol para empezar a organizar el servidor.
          </Text>
        </View>
      ) : (
        <View ref={viewportRef} collapsable={false} style={styles.rolesList}>
          <CustomScroll
            style={styles.rolesScroll}
            contentContainerStyle={styles.rolesListContent}
            scrollRef={scrollRef}
            scrollEnabled={!draggingRole}
            onScroll={event => {
              contentOffsetRef.current = event.nativeEvent.contentOffset.y;
            }}
            onContentSizeChange={(_width, height) => {
              contentHeightRef.current = height;
            }}>
            {filteredRoles.map((role, index) => {
              const isEveryone = role.position === EVERYONE_POSITION;
              const count = memberCounts.get(role.roleId) ?? 0;
              const isSelected = selectedRole?.roleId === role.roleId;
              const isFirstEveryone =
                isEveryone &&
                (index === 0 ||
                  filteredRoles[index - 1]?.position !== EVERYONE_POSITION);

              return (
                <View key={role.roleId}>
                  {/* Separador antes de @everyone */}
                  {isFirstEveryone && (
                    <View style={styles.everyoneSeparator}>
                      <View style={styles.everyoneSeparatorLine} />
                      <Text
                        variant="label"
                        style={styles.everyoneSeparatorLabel}>
                        Rol base
                      </Text>
                      <View style={styles.everyoneSeparatorLine} />
                    </View>
                  )}
                  <RoleRowWrapper
                    role={role}
                    isEveryone={isEveryone}
                    isSelected={isSelected}
                    isSubmitting={isSubmitting}
                    count={count}
                    onSelect={selectRole}
                    onDrop={handleRoleDrop}
                    onKeyboardMove={handleRoleKeyboardMove}
                  />
                </View>
              );
            })}
          </CustomScroll>
        </View>
      )}

      <RoleDragPreview />

      {isCreating && (
        <View style={styles.creatingHint}>
          <Text variant="muted">
            Completá el formulario a la derecha para crear el rol.
          </Text>
        </View>
      )}
    </View>
  );

  const formContent = (
    <View style={styles.formPanel}>
      {isCreating ? (
        <RoleForm
          title="Crear rol"
          subtitle="Definí el nombre, color y permisos del nuevo rol."
          formState={formState}
          onChange={setFormState}
          onSubmit={handleSubmit}
          isSubmitting={isSubmitting}
          onCancel={() => {
            setIsCreating(false);
            if (isCompact) {
              setMobileView('list');
            }
          }}
          canSubmit={formState.name.trim().length > 0}
        />
      ) : selectedRole ? (
        <RoleForm
          // El formulario de edición conserva su estado interno (confirmación
          // de borrado, picker de color) mientras cambia de rol: sin esta key,
          // seguiría en confirmación al pasar de un rol a otro.
          key={`edit-role-${selectedRole.roleId}`}
          title={isEveryoneRole ? '@everyone' : selectedRole.name}
          subtitle={
            isEveryoneRole
              ? 'Rol base: lo tienen todos los miembros.'
              : `${memberCounts.get(selectedRole.roleId) ?? 0} ${
                  (memberCounts.get(selectedRole.roleId) ?? 0) === 1
                    ? 'miembro'
                    : 'miembros'
                }`
          }
          formState={formState}
          onChange={setFormState}
          onSubmit={handleSubmit}
          isSubmitting={isSubmitting}
          onCancel={() => {
            setSelectedRole(null);
            if (isCompact) {
              setMobileView('list');
            }
          }}
          canSubmit={formState.name.trim().length > 0}
          showDelete={!isEveryoneRole}
          onDelete={() => {
            void confirmDelete(selectedRole);
          }}
          isEveryoneRole={isEveryoneRole}
          role={selectedRole}
          members={members}
          memberCount={memberCounts.get(selectedRole.roleId) ?? 0}
          memberSearch={memberSearch}
          onMemberSearchChange={setMemberSearch}
          onToggleRoleMembership={toggleRoleMembership}
        />
      ) : (
        <View style={styles.formEmpty}>
          <Icon name="groups" color={colors.textMuted} width={48} height={48} />
          <Text variant="body" style={styles.formEmptyTitle}>
            Sin selección
          </Text>
          <Text variant="muted" style={styles.formEmptyText}>
            Seleccioná un rol de la lista o creá uno nuevo.
          </Text>
        </View>
      )}
    </View>
  );

  if (isCompact) {
    if (mobileView === 'list') {
      return (
        <View style={styles.mobileContainer} testID={testID}>
          {onExit && (
            <PanelHeader>
              <BackButton
                accessibilityLabel="Volver a ajustes"
                onPress={onExit}
              />
              <Text variant="body" style={styles.headerText}>
                Administrar roles
              </Text>
            </PanelHeader>
          )}
          <View style={styles.contentInner}>
            <View style={styles.header}>
              <Text variant="title" style={styles.headerTitle}>
                Roles
              </Text>
              <Pressable
                accessibilityRole="button"
                style={styles.createButton}
                onPress={startCreating}
                disabled={isSubmitting}
                testID="create-role-button">
                <Icon
                  name="add"
                  color={colors.accentText}
                  width={20}
                  height={20}
                />
                <Text variant="button" style={styles.createButtonText}>
                  Crear rol
                </Text>
              </Pressable>
            </View>

            <View
              testID="roles-search-shell"
              style={[
                styles.searchBox,
                searchFocused ? styles.searchBoxFocused : null,
              ]}>
              <TextInput
                testID="roles-search-input"
                accessibilityLabel="Buscar roles"
                style={[styles.searchInput, noNativeFocusRing]}
                placeholder="Buscar roles…"
                placeholderTextColor="transparent"
                underlineColorAndroid="transparent"
                value={searchQuery}
                onChangeText={setSearchQuery}
                onFocus={() => setSearchFocused(true)}
                onBlur={() => setSearchFocused(false)}
                autoCapitalize="none"
                autoCorrect={false}
              />
              {searchQuery ? null : (
                <InputPlaceholder
                  text="Buscar roles…"
                  style={styles.placeholder}
                />
              )}
            </View>

            <ChannelDragProvider
              scrollRef={scrollRef}
              viewportRef={viewportRef}
              containerRef={containerRef}
              contentOffsetRef={contentOffsetRef}
              contentHeightRef={contentHeightRef}
              onDraggingChange={setDraggingRole}>
              {rolesListContent}
            </ChannelDragProvider>
          </View>
        </View>
      );
    }

    return (
      <View style={styles.mobileContainer} testID={testID}>
        <PanelHeader>
          <BackButton
            accessibilityLabel="Volver a la lista de roles"
            onPress={handleBackToList}
          />
          <Text variant="body" style={styles.headerText}>
            {isCreating ? 'Crear rol' : (selectedRole?.name ?? 'Roles')}
          </Text>
        </PanelHeader>
        {formContent}
      </View>
    );
  }

  return (
    <View style={styles.contentInner} testID={testID}>
      {/* Header */}
      <View style={styles.header}>
        <Text variant="title" style={styles.headerTitle}>
          Roles
        </Text>
        <Pressable
          accessibilityRole="button"
          style={styles.createButton}
          onPress={startCreating}
          disabled={isSubmitting}
          testID="create-role-button">
          <Icon name="add" color={colors.accentText} width={20} height={20} />
          <Text variant="button" style={styles.createButtonText}>
            Crear rol
          </Text>
        </Pressable>
      </View>

      <View
        testID="roles-search-shell"
        style={[
          styles.searchBox,
          searchFocused ? styles.searchBoxFocused : null,
        ]}>
        <TextInput
          testID="roles-search-input"
          accessibilityLabel="Buscar roles"
          style={[styles.searchInput, noNativeFocusRing]}
          placeholder="Buscar roles…"
          placeholderTextColor="transparent"
          underlineColorAndroid="transparent"
          value={searchQuery}
          onChangeText={setSearchQuery}
          onFocus={() => setSearchFocused(true)}
          onBlur={() => setSearchFocused(false)}
          autoCapitalize="none"
          autoCorrect={false}
        />
        {searchQuery ? null : (
          <InputPlaceholder text="Buscar roles…" style={styles.placeholder} />
        )}
      </View>

      {/* Split view: lista + panel lateral */}
      <ChannelDragProvider
        scrollRef={scrollRef}
        viewportRef={viewportRef}
        containerRef={containerRef}
        contentOffsetRef={contentOffsetRef}
        contentHeightRef={contentHeightRef}
        onDraggingChange={setDraggingRole}>
        <View style={styles.splitView}>
          {rolesListContent}
          {formContent}
        </View>
      </ChannelDragProvider>
    </View>
  );
}

/** La búsqueda mira el nombre visible y el username. */
function matchesMember(member: ServerMember, query: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return (
    member.name.toLowerCase().includes(q) ||
    (member.username?.toLowerCase().includes(q) ?? false)
  );
}

/* ============================================================
 * Formulario de rol (creación y edición)
 * ============================================================ */

type RoleFormTab = 'display' | 'permissions' | 'members';

/** Colores sugeridos; el selector personalizado y el hex permiten cualquier otro. */
const ROLE_COLOR_PRESETS = [
  '#5B6EF5',
  '#3BA55D',
  '#FAA61A',
  '#ED4245',
  '#EB459E',
  '#9B59B6',
  '#1ABC9C',
  '#E67E22',
  '#95A5A6',
  '#607D8B',
];

function RoleForm({
  title,
  subtitle,
  formState,
  onChange,
  onSubmit,
  isSubmitting,
  onCancel,
  canSubmit,
  showDelete = false,
  onDelete,
  isEveryoneRole = false,
  role,
  members,
  memberCount,
  memberSearch,
  onMemberSearchChange,
  onToggleRoleMembership,
}: {
  title: string;
  subtitle: string;
  formState: RoleFormState;
  onChange: (state: RoleFormState) => void;
  onSubmit: () => void;
  isSubmitting: boolean;
  onCancel: () => void;
  canSubmit: boolean;
  showDelete?: boolean;
  onDelete?: () => void;
  isEveryoneRole?: boolean;
  role?: Role | null;
  members?: ServerMember[];
  memberCount?: number;
  memberSearch?: string;
  onMemberSearchChange?: (text: string) => void;
  onToggleRoleMembership?: (member: ServerMember) => Promise<void>;
}) {
  const [showColorPicker, setShowColorPicker] = useState(false);
  // La confirmación vive en el formulario (no en un Alert): Alert.alert no
  // existe en react-native-web y el tacho no borraba nada en web.
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  // @everyone solo tiene permisos editables (y fijos); los demás arrancan por su nombre y color.
  const canManageMembers = Boolean(
    role && !isEveryoneRole && onToggleRoleMembership,
  );
  const tabs: {id: RoleFormTab; label: string}[] = isEveryoneRole
    ? [{id: 'permissions', label: 'Permisos'}]
    : [
        {id: 'display', label: 'Visualización'},
        {id: 'permissions', label: 'Permisos'},
        ...(canManageMembers
          ? [
              {
                id: 'members' as const,
                label: `Miembros (${memberCount ?? 0})`,
              },
            ]
          : []),
      ];
  const [tab, setTab] = useState<RoleFormTab>(
    isEveryoneRole ? 'permissions' : 'display',
  );

  const handleColorChange = (color: string) => {
    onChange({...formState, color: color.toUpperCase()});
  };

  const togglePermission = (perm: PermissionKey) => {
    // @everyone es inmutable: nunca modifica sus permisos, ni por accidente desde la UI.
    if (isEveryoneRole) return;
    const current = new Set(formState.permissions);
    if (current.has(perm)) {
      current.delete(perm);
    } else {
      current.add(perm);
    }
    onChange({...formState, permissions: Array.from(current)});
  };

  const filteredMembers = [...(members ?? [])]
    .sort((a, b) => a.name.localeCompare(b.name))
    .filter(member => matchesMember(member, memberSearch ?? ''));

  const displayTab = (
    <View style={styles.formFields}>
      <TextField
        label="Nombre"
        placeholder="Nombre del rol"
        value={formState.name}
        onChangeText={text => onChange({...formState, name: text})}
        hint="Hasta 30 caracteres."
        error={
          !canSubmit && formState.name.trim().length === 0
            ? 'El nombre es obligatorio'
            : undefined
        }
        editable={!isEveryoneRole}
        maxLength={30}
        testID="role-form-name"
      />

      {/* Color: el hex ocupa el ancho como el nombre; debajo, la paleta y el selector libre. */}
      <View style={styles.field}>
        <TextField
          label="Color"
          placeholder="#RRGGBB"
          value={formState.color}
          onChangeText={handleColorChange}
          hint="Elegí uno de la paleta o escribí seis dígitos hexadecimales, con #."
          editable={!isEveryoneRole}
          maxLength={7}
          testID="role-form-color"
        />
        <View style={styles.colorPalette}>
          {ROLE_COLOR_PRESETS.map(color => {
            const selected = formState.color.toUpperCase() === color;
            return (
              <Pressable
                key={color}
                accessibilityRole="button"
                accessibilityLabel={`Usar el color ${color}`}
                accessibilityState={{selected}}
                disabled={isEveryoneRole}
                onPress={() => handleColorChange(color)}
                style={[
                  styles.colorPreset,
                  {backgroundColor: color},
                  selected ? styles.colorPresetSelected : null,
                ]}
                testID={`role-form-color-preset-${color}`}
              />
            );
          })}
          {Platform.OS === 'web' ? (
            // El swatch es el picker: input type="color" invisible encima abre el selector nativo del navegador
            <View
              style={[
                styles.colorPreset,
                styles.colorCustom,
                {backgroundColor: formState.color},
              ]}>
              <Icon
                name="edit"
                color={colors.textPrimary}
                width={14}
                height={14}
              />
              <input
                type="color"
                value={
                  /^#[0-9A-Fa-f]{6}$/.test(formState.color)
                    ? formState.color
                    : DEFAULT_ROLE_COLOR
                }
                onChange={e => handleColorChange(e.target.value)}
                disabled={isEveryoneRole}
                aria-label="Elegir otro color"
                data-testid="role-form-color-swatch"
                style={{
                  position: 'absolute',
                  inset: 0,
                  width: '100%',
                  height: '100%',
                  opacity: 0,
                  cursor: isEveryoneRole ? 'default' : 'pointer',
                }}
              />
            </View>
          ) : (
            <Pressable
              onPress={() =>
                !isEveryoneRole && setShowColorPicker(prev => !prev)
              }
              disabled={isEveryoneRole}
              accessibilityRole="button"
              accessibilityLabel="Elegir otro color"
              style={({pressed}) => [
                styles.colorPreset,
                styles.colorCustom,
                {backgroundColor: formState.color},
                pressed && !isEveryoneRole && styles.colorSwatchPressed,
              ]}
              testID="role-form-color-swatch">
              <Icon
                name="edit"
                color={colors.textPrimary}
                width={14}
                height={14}
              />
            </Pressable>
          )}
        </View>
        {Platform.OS !== 'web' && !isEveryoneRole && showColorPicker && (
          <ColorPicker
            color={formState.color}
            onColorChange={handleColorChange}
            style={styles.colorPicker}
          />
        )}
      </View>
    </View>
  );

  const permissionsTab = (
    <View style={styles.formFields}>
      {isEveryoneRole ? (
        <Text variant="muted">
          Los permisos de @everyone son fijos: los recibe todo miembro.
        </Text>
      ) : null}
      {Object.entries(PERMISSION_CATEGORIES).map(([category, perms]) => (
        <View key={category} style={styles.permissionCard}>
          <Text variant="label" style={styles.permissionCategoryLabel}>
            {category}
          </Text>
          {perms.map((perm, index) => (
            <View
              key={perm}
              style={[
                styles.permissionRow,
                index > 0 ? styles.permissionRowDivided : null,
              ]}>
              <View style={styles.permissionCopy}>
                <Text variant="body" style={styles.permissionRowLabel}>
                  {PERMISSION_LABELS[perm]}
                </Text>
                <Text variant="muted" style={styles.permissionDescription}>
                  {PERMISSION_DESCRIPTIONS[perm]}
                </Text>
              </View>
              <Switch
                value={
                  isEveryoneRole
                    ? EVERYONE_PERMISSIONS.includes(perm)
                    : formState.permissions.includes(perm)
                }
                onValueChange={() => togglePermission(perm)}
                disabled={isEveryoneRole}
                accessibilityLabel={PERMISSION_LABELS[perm]}
                testID={`permission-toggle-${perm}`}
              />
            </View>
          ))}
        </View>
      ))}
    </View>
  );

  const membersTab =
    role && canManageMembers && onToggleRoleMembership ? (
      <View style={styles.formFields}>
        <TextField
          label="Buscar miembros"
          placeholder="Buscar miembros…"
          value={memberSearch ?? ''}
          onChangeText={onMemberSearchChange ?? (() => {})}
          testID="member-search-input"
        />
        {filteredMembers.length === 0 ? (
          <Text variant="muted" style={styles.emptyMemberText}>
            {memberSearch
              ? 'No hay miembros que coincidan con la búsqueda.'
              : 'Este servidor todavía no tiene miembros.'}
          </Text>
        ) : (
          <View style={styles.memberList}>
            {filteredMembers.map(member => {
              const hasRole = (member.roles ?? []).includes(role.name);
              const username = member.username ?? member.id;
              return (
                <View key={member.id} style={styles.memberItem}>
                  <Avatar
                    label={member.initials}
                    color={member.color}
                    uri={member.photo ?? null}
                    crop={member.avatarCrop ?? null}
                    size={32}
                  />
                  <View style={styles.memberIdentity}>
                    <Text
                      variant="body"
                      numberOfLines={1}
                      style={styles.memberName}>
                      {member.name}
                    </Text>
                    <Text
                      variant="muted"
                      numberOfLines={1}
                      style={styles.memberUsername}>
                      @{username}
                    </Text>
                  </View>
                  <Switch
                    value={hasRole}
                    onValueChange={() => onToggleRoleMembership(member)}
                    disabled={isSubmitting}
                    accessibilityLabel={
                      hasRole
                        ? `Quitar rol a ${member.name}`
                        : `Asignar rol a ${member.name}`
                    }
                    testID={`toggle-role-member-${username}`}
                  />
                </View>
              );
            })}
          </View>
        )}
      </View>
    ) : null;

  const activeTab = tabs.some(item => item.id === tab)
    ? tab
    : (tabs[0]?.id ?? 'display');

  return (
    <View style={styles.formPanelInner}>
      {/* Header: color, nombre, cuántos lo tienen y eliminar */}
      <View style={styles.roleFormHeader}>
        <View style={styles.roleFormHeaderLeft}>
          <View
            style={[
              styles.roleFormColorSwatch,
              {backgroundColor: formState.color},
            ]}
          />
          <View style={styles.roleFormHeaderText}>
            <Text variant="title" style={styles.roleFormTitle}>
              {title}
            </Text>
            <Text variant="subtitle" style={styles.roleFormSubtitle}>
              {subtitle}
            </Text>
          </View>
        </View>
        {showDelete && onDelete && (
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`Eliminar ${title}`}
            style={({pressed}) => [
              styles.roleFormDeleteButton,
              pressed ? styles.roleFormDeleteButtonPressed : null,
            ]}
            onPress={() => setConfirmingDelete(true)}
            testID="role-form-delete">
            <Icon name="delete" color={colors.danger} width={16} height={16} />
            <Text variant="button" style={styles.roleFormDeleteText}>
              Eliminar rol
            </Text>
          </Pressable>
        )}
      </View>

      {tabs.length > 1 ? (
        <View style={styles.formTabs} accessibilityRole="tablist">
          {tabs.map(item => {
            const selected = item.id === activeTab;
            return (
              <Pressable
                key={item.id}
                accessibilityRole="tab"
                accessibilityState={{selected}}
                onPress={() => setTab(item.id)}
                style={[
                  styles.formTab,
                  selected ? styles.formTabSelected : null,
                ]}
                testID={`role-form-tab-${item.id}`}>
                <Text
                  variant="button"
                  style={
                    selected ? styles.formTabTextSelected : styles.formTabText
                  }>
                  {item.label}
                </Text>
              </Pressable>
            );
          })}
        </View>
      ) : null}

      <CustomScroll
        style={styles.formScroll}
        contentContainerStyle={styles.formScrollContent}>
        {activeTab === 'display'
          ? displayTab
          : activeTab === 'permissions'
            ? permissionsTab
            : membersTab}
      </CustomScroll>

      <View style={styles.formActions}>
        {confirmingDelete ? (
          <>
            <Text variant="body" style={styles.deleteConfirmText}>
              ¿Eliminar el rol “{title}”? Esta acción no se puede deshacer.
            </Text>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={`Confirmar eliminación de ${title}`}
              style={[styles.formButton, styles.formButtonDanger]}
              onPress={() => {
                setConfirmingDelete(false);
                onDelete?.();
              }}
              disabled={isSubmitting}
              testID="role-form-delete-confirm">
              <Text variant="button" style={styles.formButtonText}>
                {isSubmitting ? 'Eliminando…' : 'Eliminar'}
              </Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Cancelar eliminación"
              style={[styles.formButton, styles.formButtonCancel]}
              onPress={() => setConfirmingDelete(false)}
              disabled={isSubmitting}
              testID="role-form-delete-cancel">
              <Text variant="button" style={styles.formButtonCancelText}>
                Volver
              </Text>
            </Pressable>
          </>
        ) : (
          <>
            <Pressable
              accessibilityRole="button"
              style={[styles.formButton, styles.formButtonCancel]}
              onPress={onCancel}
              disabled={isSubmitting}>
              <Text variant="button" style={styles.formButtonCancelText}>
                Cancelar
              </Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              style={[
                styles.formButton,
                canSubmit
                  ? styles.formButtonPrimary
                  : styles.formButtonDisabled,
              ]}
              onPress={canSubmit ? onSubmit : undefined}
              disabled={isSubmitting || !canSubmit}
              testID="role-form-submit">
              <Text variant="button" style={styles.formButtonText}>
                {isSubmitting ? 'Guardando…' : 'Guardar'}
              </Text>
            </Pressable>
          </>
        )}
      </View>
    </View>
  );
}

/* ============================================================
 * Estilos
 * ============================================================ */
const styles = StyleSheet.create({
  mobileContainer: {
    flex: 1,
    width: '100%',
  },
  contentInner: {
    flex: 1,
    width: '100%',
    paddingHorizontal: spacing.lg,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginBottom: spacing.md,
    marginTop: spacing.md,
  },
  headerTitle: {
    color: colors.textPrimary,
    fontSize: 24,
    fontWeight: '700',
  },
  createButton: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: radii.sm,
    backgroundColor: colors.accent,
    marginRight: spacing.md,
  },
  createButtonText: {
    color: colors.accentText,
    fontWeight: '600',
  },
  searchBox: {
    marginBottom: spacing.md,
    maxWidth: 360,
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
    gap: spacing.sm,
    padding: spacing.xl,
  },
  emptyTitle: {
    color: colors.textPrimary,
    fontSize: 16,
    fontWeight: '600',
  },
  emptyDescription: {
    textAlign: 'center',
    maxWidth: 300,
    color: colors.textMuted,
  },
  splitView: {
    flex: 1,
    flexDirection: 'row',
  },
  rolesListContainer: {
    width: 260,
    flexGrow: 0,
    flexShrink: 0,
    backgroundColor: colors.card,
    borderRightWidth: 1,
    borderRightColor: colors.divider,
    display: 'flex',
    flexDirection: 'column',
  },
  rolesListContainerMobile: {
    width: undefined,
    flexGrow: 1,
    flexShrink: 1,
    borderRightWidth: 0,
  },
  headerText: {
    flex: 1,
    fontWeight: '700',
  },
  rolesList: {
    flex: 1,
    minHeight: 0,
  },
  rolesScroll: {
    flex: 1,
    minHeight: 0,
  },
  rolesListContent: {
    padding: spacing.xs,
    gap: 2,
  },
  creatingHint: {
    padding: spacing.md,
    borderTopWidth: 1,
    borderTopColor: colors.divider,
  },
  // Separador antes de @everyone
  everyoneSeparator: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    gap: spacing.sm,
  },
  everyoneSeparatorLine: {
    flex: 1,
    height: 1,
    backgroundColor: colors.divider,
  },
  everyoneSeparatorLabel: {
    color: colors.textMuted,
    fontSize: 10,
    fontWeight: '600',
    textTransform: 'uppercase',
  },
  // Fila de rol
  roleRow: {
    width: '100%',
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.sm,
    backgroundColor: 'transparent',
    minHeight: 44,
  },
  roleRowSelected: {
    backgroundColor: colors.successSurface,
  },
  roleRowPressed: {
    backgroundColor: colors.input,
  },
  roleRowHover: {
    backgroundColor: colors.input,
  },
  dragHandle: {
    width: 20,
    height: 32,
    alignItems: 'center',
    justifyContent: 'center',
  },
  roleColorDot: {
    width: 12,
    height: 12,
    borderRadius: 6,
    flexShrink: 0,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  roleInfo: {
    flex: 1,
    minWidth: 0,
    gap: 1,
  },
  roleName: {
    color: colors.textPrimary,
    fontSize: 14,
    fontWeight: '500',
  },
  roleCount: {
    color: colors.textMuted,
    fontSize: 11,
  },
  floatingPreview: {
    position: 'absolute',
    left: spacing.sm,
    right: spacing.sm,
    zIndex: 30,
    elevation: 8,
    borderRadius: radii.sm,
    backgroundColor: colors.card,
    boxShadow: shadows.raised,
  },
  // Panel derecho (formulario)
  formPanel: {
    flex: 1,
    backgroundColor: colors.card,
    minWidth: 0,
  },
  // El editor usa el ancho disponible junto a la lista; el tope solo evita líneas eternas.
  formPanelInner: {
    flex: 1,
    width: '100%',
    maxWidth: 900,
  },
  formScroll: {
    flex: 1,
  },
  formScrollContent: {
    paddingBottom: spacing.xl,
  },
  // Header del formulario de rol
  roleFormHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: spacing.md,
    paddingHorizontal: spacing.lg,
    paddingTop: spacing.lg,
    paddingBottom: spacing.md,
  },
  roleFormHeaderLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    flex: 1,
  },
  roleFormColorSwatch: {
    width: 32,
    height: 32,
    borderRadius: 16,
    borderWidth: 2,
    borderColor: colors.divider,
  },
  roleFormHeaderText: {
    flex: 1,
    gap: 2,
  },
  roleFormTitle: {
    color: colors.textPrimary,
    fontSize: 18,
    fontWeight: '700',
  },
  roleFormSubtitle: {
    color: colors.textMuted,
    fontSize: 12,
  },
  roleFormDeleteButton: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    minHeight: 36,
    paddingHorizontal: spacing.md,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.danger,
  },
  roleFormDeleteButtonPressed: {
    backgroundColor: colors.dangerSurface,
  },
  roleFormDeleteText: {
    color: colors.danger,
  },
  // Pestañas del editor
  formTabs: {
    flexDirection: 'row',
    gap: spacing.lg,
    paddingHorizontal: spacing.lg,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
    marginBottom: spacing.lg,
  },
  formTab: {
    paddingVertical: spacing.sm,
    borderBottomWidth: 2,
    borderBottomColor: 'transparent',
    marginBottom: -1,
  },
  formTabSelected: {
    borderBottomColor: colors.accent,
  },
  formTabText: {
    color: colors.textMuted,
  },
  formTabTextSelected: {
    color: colors.textPrimary,
  },
  formFields: {
    gap: spacing.lg,
    paddingHorizontal: spacing.lg,
  },
  field: {
    gap: spacing.xs,
  },
  colorPalette: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  colorPreset: {
    width: 32,
    height: 32,
    borderRadius: 16,
    borderWidth: 2,
    borderColor: 'transparent',
  },
  colorPresetSelected: {
    borderColor: colors.textPrimary,
  },
  // El último círculo abre el selector libre; muestra el color actual con un lápiz.
  colorCustom: {
    overflow: 'hidden',
    alignItems: 'center',
    justifyContent: 'center',
    borderColor: colors.divider,
  },
  colorSwatchPressed: {
    opacity: 0.7,
  },
  colorPicker: {
    marginTop: spacing.xs,
  },
  // Permisos: una tarjeta por categoría
  permissionCard: {
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.background,
  },
  permissionCategoryLabel: {
    color: colors.textMuted,
    fontSize: 11,
    fontWeight: '600',
    textTransform: 'uppercase',
    letterSpacing: 0.5,
    marginBottom: spacing.xs,
  },
  permissionRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.md,
    paddingVertical: spacing.sm,
  },
  permissionRowDivided: {
    borderTopWidth: 1,
    borderTopColor: colors.divider,
  },
  permissionCopy: {
    flex: 1,
    minWidth: 0,
    gap: 2,
  },
  permissionRowLabel: {
    color: colors.textPrimary,
    fontSize: 14,
    fontWeight: '600',
  },
  permissionDescription: {
    fontSize: 12,
  },
  // Miembros
  emptyMemberText: {
    textAlign: 'center',
    paddingVertical: spacing.md,
    color: colors.textMuted,
  },
  memberList: {
    gap: spacing.xs,
  },
  memberItem: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    backgroundColor: colors.card,
    borderRadius: radii.sm,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  memberIdentity: {
    flex: 1,
    minWidth: 0,
  },
  memberName: {
    color: colors.textPrimary,
    fontSize: 14,
  },
  memberUsername: {
    fontSize: 12,
    color: colors.textMuted,
  },
  // Acciones del formulario
  formActions: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'flex-end',
    gap: spacing.md,
    paddingTop: spacing.md,
    borderTopWidth: 1,
    borderTopColor: colors.divider,
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.md,
  },
  deleteConfirmText: {
    flex: 1,
    minWidth: 0,
    color: colors.textPrimary,
    fontSize: 13,
  },
  formButton: {
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    borderRadius: radii.sm,
    alignItems: 'center',
    minWidth: 100,
  },
  formButtonPrimary: {
    backgroundColor: colors.accent,
  },
  formButtonDisabled: {
    backgroundColor: colors.input,
    opacity: 0.5,
  },
  formButtonCancel: {
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  formButtonDanger: {
    backgroundColor: colors.danger,
  },
  formButtonText: {
    color: colors.accentText,
    fontWeight: '600',
  },
  formButtonCancelText: {
    color: colors.textPrimary,
  },
  formEmpty: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
    gap: spacing.md,
    padding: spacing.xl,
  },
  formEmptyTitle: {
    color: colors.textPrimary,
    fontSize: 16,
    fontWeight: '600',
  },
  formEmptyText: {
    textAlign: 'center',
    maxWidth: 300,
    color: colors.textMuted,
  },
});
