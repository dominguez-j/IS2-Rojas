import {useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  colors,
  Icon,
  minTouchTarget,
  radii,
  SecondaryButton,
  spacing,
  Text,
  type IconName,
} from '@discordia/design-system';

type ProfileActionsProps = {
  hasChanges: boolean;
  onSave: () => void;
  showSave?: boolean;
  compact?: boolean;
  onLogout?: () => void;
  onConfigurePin?: () => void;
  onOpenTwoFactorSettings?: () => void;
  onOpenPoints?: () => void;
  onOpenBlockedUsers?: () => void;
  onOpenAccountSwitcher?: () => void;
};

export function ProfileActions({
  hasChanges,
  onSave,
  showSave = true,
  compact = false,
  onLogout,
  onConfigurePin,
  onOpenTwoFactorSettings,
  onOpenPoints,
  onOpenBlockedUsers,
  onOpenAccountSwitcher,
}: ProfileActionsProps) {
  const [confirmingLogout, setConfirmingLogout] = useState(false);
  const [hoveredLogout, setHoveredLogout] = useState(false);

  const settings: {
    label: string;
    icon: IconName;
    onPress?: () => void;
  }[] = [
    {label: 'Configurar PIN', icon: 'lock', onPress: onConfigurePin},
    {
      label: 'Verificación en dos pasos',
      icon: 'checkCircle',
      onPress: onOpenTwoFactorSettings,
    },
    {label: 'Puntos', icon: 'label', onPress: onOpenPoints},
    {label: 'Usuarios bloqueados', icon: 'block', onPress: onOpenBlockedUsers},
    {
      label: 'Cambiar de cuenta',
      icon: 'swap',
      onPress: compact ? onOpenAccountSwitcher : undefined,
    },
  ];

  return (
    <View style={[styles.buttonRow, compact && styles.compactActions]}>
      {showSave ? (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Guardar cambios"
          accessibilityState={{disabled: !hasChanges}}
          style={[
            styles.saveButton,
            compact && styles.compactSave,
            !hasChanges && styles.saveButtonDisabled,
          ]}
          onPress={onSave}
          disabled={!hasChanges}>
          <Text variant="body" style={styles.saveButtonText}>
            Guardar
          </Text>
        </Pressable>
      ) : null}
      {settings.map(({label, icon, onPress}) =>
        onPress ? (
          <Pressable
            key={label}
            accessibilityRole="button"
            accessibilityLabel={label}
            style={[styles.secondaryAction, compact && styles.compactAction]}
            onPress={onPress}>
            {compact ? <Icon name={icon} color={colors.textMuted} /> : null}
            <Text
              variant="body"
              style={[
                styles.secondaryActionText,
                compact && styles.compactActionLabel,
              ]}>
              {label}
            </Text>
            {compact ? (
              <Icon name="chevronRight" color={colors.textMuted} />
            ) : null}
          </Pressable>
        ) : null,
      )}
      {!compact && onOpenAccountSwitcher ? (
        <SecondaryButton
          compact
          title="Cambiar de cuenta"
          onPress={onOpenAccountSwitcher}
        />
      ) : null}
      {onLogout && !confirmingLogout ? (
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Cerrar sesión"
          style={[
            styles.logoutButton,
            compact && styles.compactLogout,
            hoveredLogout && styles.logoutButtonHover,
          ]}
          onPress={() => setConfirmingLogout(true)}
          onHoverIn={() => setHoveredLogout(true)}
          onHoverOut={() => setHoveredLogout(false)}>
          <Text
            variant="body"
            style={[
              styles.logoutButtonText,
              hoveredLogout && styles.logoutButtonTextHover,
            ]}>
            Cerrar sesión
          </Text>
        </Pressable>
      ) : null}
      {onLogout && confirmingLogout ? (
        <View
          style={[styles.logoutConfirmRow, compact && styles.compactConfirm]}>
          <Text variant="body" style={styles.logoutConfirmText}>
            ¿Seguro?
          </Text>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Confirmar cierre de sesión"
            style={styles.logoutConfirmButton}
            onPress={() => {
              setConfirmingLogout(false);
              onLogout();
            }}>
            <Text variant="body" style={styles.logoutConfirmButtonText}>
              Sí, salir
            </Text>
          </Pressable>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cancelar cierre de sesión"
            style={styles.logoutCancelButton}
            onPress={() => setConfirmingLogout(false)}>
            <Text variant="body" style={styles.logoutCancelButtonText}>
              Volver
            </Text>
          </Pressable>
        </View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  buttonRow: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'center',
    alignItems: 'center',
    gap: spacing.md,
    marginTop: spacing.sm,
  },
  compactActions: {
    flexDirection: 'column',
    flexWrap: 'nowrap',
    alignItems: 'stretch',
    gap: spacing.xs,
    marginTop: 0,
  },
  compactSave: {minHeight: minTouchTarget},
  compactAction: {
    minHeight: minTouchTarget,
    flexDirection: 'row',
    justifyContent: 'flex-start',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
  },
  compactActionLabel: {flex: 1},
  compactLogout: {minHeight: minTouchTarget, marginTop: spacing.xs},
  compactConfirm: {minHeight: minTouchTarget, flexWrap: 'wrap'},
  saveButton: {
    backgroundColor: colors.accent,
    borderRadius: radii.md,
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    justifyContent: 'center',
    alignItems: 'center',
  },
  saveButtonDisabled: {
    opacity: 0.4,
  },
  saveButtonText: {
    color: colors.accentText,
    fontWeight: '600',
  },
  secondaryAction: {
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    borderRadius: radii.md,
    backgroundColor: colors.input,
    justifyContent: 'center',
    alignItems: 'center',
  },
  secondaryActionText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  logoutButton: {
    paddingHorizontal: spacing.lg,
    paddingVertical: spacing.sm,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.danger,
    justifyContent: 'center',
    alignItems: 'center',
  },
  logoutButtonHover: {
    backgroundColor: colors.danger,
  },
  logoutButtonText: {
    color: colors.danger,
    fontWeight: '600',
  },
  logoutButtonTextHover: {
    color: colors.textPrimary,
  },
  logoutConfirmRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.danger,
  },
  logoutConfirmText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  logoutConfirmButton: {
    backgroundColor: colors.danger,
    borderRadius: radii.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
  },
  logoutConfirmButtonText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  logoutCancelButton: {
    borderRadius: radii.sm,
    paddingHorizontal: spacing.sm,
    paddingVertical: spacing.xs,
    backgroundColor: colors.input,
  },
  logoutCancelButtonText: {
    color: colors.textMuted,
    fontWeight: '600',
  },
});
