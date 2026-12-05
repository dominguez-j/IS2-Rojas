import {useEffect, useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  CustomScroll,
  FormActions,
  SecondaryButton,
  Switch,
  Text,
  colors,
  spacing,
  useToast,
} from '@discordia/design-system';

import {describeApiError} from '../../../../shared/errors/describeApiError';

import type {Channel} from '../../model/ServerModel';
import type {ChannelRolePermissionsOverride} from '../../model/ChannelRepository';
import type {Role} from '../../../roles/model/RoleModel';

type ChannelPermissionsContentProps = {
  channel: Channel;
  /**
   * Roles administrables por el usuario: el ViewModel ya descartó los que le quedan por encima en
   * la jerarquía, que el backend rechaza con 403.
   */
  roles: Role[];
  isSaving: boolean;
  onLoadPermissions: (
    channelId: string,
    roleId: number,
  ) => Promise<ChannelRolePermissionsOverride>;
  onOverridePermissions: (
    channelId: string,
    roleId: number,
    permissions: string[],
  ) => Promise<void>;
  testID?: string;
};

/**
 * Solo los permisos que esta pantalla administra: si el rol no los tiene en el
 * servidor, igual se pueden tildar y la sobrescritura los otorga solo acá.
 */
const PERMISSION_LABELS: Record<PermissionKey, string> = {
  view_channels: 'Ver canales',
  send_messages: 'Enviar mensajes',
  add_reactions: 'Agregar reacciones',
  connect: 'Conectarse a voz',
  manage_channels: 'Gestionar canales',
  manage_messages: 'Gestionar mensajes',
  mention_everyone: 'Mencionar a todos (@everyone)',
};

const PERMISSION_CATEGORIES = {
  Canal: [
    'view_channels',
    'send_messages',
    'add_reactions',
    'connect',
    'manage_channels',
    'manage_messages',
    'mention_everyone',
  ],
} as const;

type PermissionKey =
  (typeof PERMISSION_CATEGORIES)[keyof typeof PERMISSION_CATEGORIES][number];

/** Permisos de mensajes: en un canal de voz no hay mensajes, así que no se ofrecen. */
const TEXT_ONLY_PERMISSIONS: readonly PermissionKey[] = [
  'send_messages',
  'add_reactions',
  'manage_messages',
  'mention_everyone',
];

function appliesTo(channel: Channel, permission: string): boolean {
  return (
    channel.kind !== 'voice' ||
    !TEXT_ONLY_PERMISSIONS.includes(permission as PermissionKey)
  );
}

/**
 * Pestaña "Permisos" de los ajustes: elige un rol y sobrescribe sus permisos
 * solo en este canal. No toca los permisos del rol en el resto del servidor.
 *
 * El selector de rol usa los mismos chips redondeados que el selector de rol
 * por defecto de `EditServerContent`, y la lista de permisos sigue el formato
 * de filas con switch de `RolesContent`.
 */
export function ChannelPermissionsContent({
  channel,
  roles,
  isSaving,
  onLoadPermissions,
  onOverridePermissions,
  testID,
}: ChannelPermissionsContentProps) {
  const {showToast} = useToast();
  // El rol activo se deriva de los roles cargados: si todavía no llegaron (se
  // piden en paralelo al abrir la ruta) no hay selección, y al llegar queda el
  // primero, como en el resto de los selectores. No se usa un efecto porque
  // setear estado ahí dispararía un render en cascada.
  const [explicitRoleId, setExplicitRoleId] = useState<number | null>(null);
  const activeRole =
    roles.find(role => role.roleId === explicitRoleId) ?? roles[0] ?? null;

  // `null` = aún no se tocó ningún switch: se muestran los permisos vigentes del
  // rol activo, que el backend devuelve como estado inicial mientras no haya
  // sobrescritura en este canal; cualquier cambio deja la elección explícita en
  // estado local.
  const [editedPermissions, setEditedPermissions] =
    useState<Set<string> | null>(null);
  const [loadedPermissionsKey, setLoadedPermissionsKey] = useState<
    string | null
  >(null);
  // Una carga fallida no se trata como "sin permisos": guardar ese set vacío reemplazaría la
  // sobrescritura del canal por una que le niega todo al rol. Queda deshabilitado hasta reintentar.
  const [failedPermissionsKey, setFailedPermissionsKey] = useState<
    string | null
  >(null);
  const [reloadToken, setReloadToken] = useState(0);
  const activePermissionsKey = activeRole
    ? `${channel.id}:${activeRole.roleId}`
    : null;
  const isLoaded =
    activePermissionsKey !== null &&
    loadedPermissionsKey === activePermissionsKey;
  const loadFailed =
    !isLoaded &&
    activePermissionsKey !== null &&
    failedPermissionsKey === activePermissionsKey;
  const selectedPermissions =
    loadedPermissionsKey === activePermissionsKey && editedPermissions
      ? editedPermissions
      : new Set<string>();

  useEffect(() => {
    if (!activeRole) return;
    let cancelled = false;
    void onLoadPermissions(channel.id, activeRole.roleId)
      .then(result => {
        if (!cancelled) {
          setEditedPermissions(new Set(result.permissions));
          setLoadedPermissionsKey(activePermissionsKey);
          setFailedPermissionsKey(null);
        }
      })
      .catch(() => {
        if (!cancelled) {
          setFailedPermissionsKey(activePermissionsKey);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [
    activePermissionsKey,
    activeRole,
    channel.id,
    onLoadPermissions,
    reloadToken,
  ]);

  const canSave = !isSaving && isLoaded && activeRole !== null;

  const retryLoad = () => {
    setFailedPermissionsKey(null);
    setReloadToken(token => token + 1);
  };

  const handleSave = async () => {
    if (!activeRole || !canSave) {
      return;
    }
    try {
      await onOverridePermissions(
        channel.id,
        activeRole.roleId,
        // Uno de mensajes que quedó de antes en un canal de voz no aplica: se descarta al guardar.
        Array.from(selectedPermissions).filter(permission =>
          appliesTo(channel, permission),
        ),
      );
      showToast({
        tone: 'success',
        message: 'Permisos del canal actualizados.',
        testID: 'channel-permissions-save-toast',
      });
    } catch (caught) {
      showToast({
        message: describeApiError(
          caught,
          'No se pudo guardar los permisos. Intentá nuevamente.',
        ),
        tone: 'error',
        testID: 'channel-permissions-save-error',
      });
    }
  };

  const selectRole = (roleId: number) => {
    setExplicitRoleId(roleId);
    setEditedPermissions(null);
    setLoadedPermissionsKey(null);
  };

  const togglePermission = (permission: PermissionKey) => {
    const next = new Set(selectedPermissions);
    if (next.has(permission)) {
      next.delete(permission);
    } else {
      next.add(permission);
    }
    setEditedPermissions(next);
  };

  return (
    <View style={styles.contentInner} testID={testID}>
      <CustomScroll
        testID="channel-permissions-scroll"
        style={styles.scroll}
        contentContainerStyle={styles.scrollContent}
        keyboardShouldPersistTaps="handled">
        <Text variant="title" style={styles.contentTitle}>
          Permisos
        </Text>
        <Text variant="subtitle" style={styles.contentSubtitle}>
          Definí qué puede hacer cada rol en este canal. La sobrescritura aplica
          solo acá y no toca los permisos del rol en el resto del servidor.
        </Text>

        {roles.length > 0 ? (
          <View style={styles.formGroup}>
            <Text variant="label" style={styles.groupLabel}>
              ROL
            </Text>
            <View style={styles.chips}>
              {roles.map(role => {
                const selected = activeRole?.roleId === role.roleId;
                return (
                  <Pressable
                    key={role.roleId}
                    testID={`role-selector-${role.roleId}`}
                    accessibilityRole="button"
                    accessibilityState={{selected}}
                    style={[styles.chip, selected ? styles.chipSelected : null]}
                    onPress={() => selectRole(role.roleId)}>
                    <View
                      style={[styles.chipDot, {backgroundColor: role.color}]}
                    />
                    <Text
                      variant="label"
                      style={selected ? styles.chipTextSelected : undefined}>
                      {role.name}
                    </Text>
                  </Pressable>
                );
              })}
            </View>

            {activeRole ? (
              <>
                <Text variant="label" style={styles.groupLabel}>
                  PERMISOS DE {activeRole.name.toUpperCase()}
                </Text>
                {loadFailed ? (
                  <View
                    style={styles.loadError}
                    testID="channel-permissions-load-error">
                    <Text variant="body">
                      No se pudieron cargar los permisos de este rol en el
                      canal.
                    </Text>
                    <SecondaryButton
                      title="Reintentar"
                      accessibilityLabel="Reintentar la carga de permisos del rol"
                      onPress={retryLoad}
                      testID="channel-permissions-retry"
                    />
                  </View>
                ) : (
                  <View style={styles.permissionsList}>
                    {Object.entries(PERMISSION_CATEGORIES).map(
                      ([category, perms]) => (
                        <View key={category} style={styles.permissionCategory}>
                          <Text
                            variant="label"
                            style={styles.permissionCategoryLabel}>
                            {category}
                          </Text>
                          {perms
                            .filter(perm => appliesTo(channel, perm))
                            .map(perm => (
                              <View key={perm} style={styles.permissionRow}>
                                <Switch
                                  value={selectedPermissions.has(perm)}
                                  onValueChange={() => togglePermission(perm)}
                                  testID={`permission-toggle-${perm}`}
                                />
                                <Text
                                  variant="body"
                                  style={styles.permissionRowLabel}>
                                  {PERMISSION_LABELS[perm]}
                                </Text>
                              </View>
                            ))}
                        </View>
                      ),
                    )}
                  </View>
                )}
              </>
            ) : null}
          </View>
        ) : (
          <Text variant="muted">
            No hay roles configurados en este servidor.
          </Text>
        )}
      </CustomScroll>

      <View style={styles.formActions}>
        <FormActions
          onSubmit={handleSave}
          submitTitle={isSaving ? 'Guardando…' : 'Guardar permisos del rol'}
          submitTestID="save-role-permissions-button"
          isSubmitting={isSaving}
          submitDisabled={!canSave}
          cancelable={false}
        />
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  contentInner: {
    flex: 1,
    maxWidth: 640,
    alignSelf: 'center',
    width: '100%',
  },
  scroll: {
    flex: 1,
  },
  loadError: {
    gap: spacing.sm,
    alignItems: 'flex-start',
  },
  scrollContent: {
    padding: spacing.lg,
    paddingBottom: spacing.md,
  },
  formActions: {
    paddingHorizontal: spacing.lg,
    paddingBottom: spacing.lg,
  },
  contentTitle: {
    marginBottom: spacing.xs,
  },
  contentSubtitle: {
    marginBottom: spacing.xl,
    lineHeight: 20,
  },
  formGroup: {
    gap: spacing.sm,
  },
  groupLabel: {
    color: colors.textMuted,
    marginTop: spacing.sm,
  },
  chips: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: spacing.sm,
  },
  chip: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.xs,
    paddingHorizontal: spacing.md,
    paddingVertical: spacing.sm,
    borderRadius: 999,
    borderWidth: 1,
    borderColor: colors.divider,
    minHeight: 36,
  },
  chipSelected: {
    borderColor: colors.accent,
    backgroundColor: colors.iconButtonPress,
  },
  chipDot: {
    width: 10,
    height: 10,
    borderRadius: 5,
  },
  chipTextSelected: {
    color: colors.accent,
  },
  // Mismo formato de filas con switch que RolesContent.
  permissionsList: {
    gap: spacing.md,
  },
  permissionCategory: {
    gap: spacing.xs,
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
    justifyContent: 'space-between',
    paddingVertical: spacing.xs,
    borderBottomWidth: 1,
    borderBottomColor: colors.divider,
  },
  permissionRowLabel: {
    color: colors.textPrimary,
    fontSize: 14,
    flex: 1,
    marginLeft: spacing.md,
  },
});
