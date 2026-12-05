import {useRef, useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  Popover,
  StateAvatar,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';
import type {AvatarCrop} from '@discordia/contracts';

type AvatarPickerProps = {
  username: string;
  avatarUri: string | null;
  crop?: AvatarCrop | null;
  stateColor: string;
  hasCustomPhoto: boolean;
  avatarError: string | null;
  onPickImage: () => void;
  /** Sin callback no se ofrece ajustar el recorte (p. ej. sin ícono). */
  onEditCrop?: () => void;
  onRemoveAvatar: () => void;
  onAvatarError: (error: string | null) => void;
};

export function ServerAvatarPicker({
  username,
  avatarUri,
  crop = null,
  stateColor,
  hasCustomPhoto,
  avatarError,
  onPickImage,
  onEditCrop,
  onRemoveAvatar,
  onAvatarError,
}: AvatarPickerProps) {
  const [menuOpen, setMenuOpen] = useState(false);
  const [hovered, setHovered] = useState(false);
  const [hoveredAction, setHoveredAction] = useState<string | null>(null);
  const anchorRef = useRef<View>(null);

  const handlePickImage = async () => {
    setMenuOpen(false);
    onAvatarError(null);
    await onPickImage();
  };

  return (
    <>
      <View style={styles.avatarContainer}>
        <View ref={anchorRef} collapsable={false} style={styles.avatarAnchor}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cambiar imagen de perfil"
            style={styles.avatarButton}
            onPress={() => setMenuOpen(prev => !prev)}
            onHoverIn={() => setHovered(true)}
            onHoverOut={() => setHovered(false)}>
            <View style={styles.avatarImage}>
              <StateAvatar
                label={username.slice(0, 2).toUpperCase()}
                size={96}
                uri={avatarUri}
                crop={crop}
                testID="profile-avatar"
                stateColor={stateColor}
                indicatorTestID="profile-state-indicator">
                {hovered && !menuOpen && (
                  <View style={styles.hoverOverlay}>
                    <Text variant="muted" style={styles.hoverText}>
                      Cambiar
                    </Text>
                  </View>
                )}
              </StateAvatar>
            </View>
          </Pressable>
        </View>
      </View>
      {avatarError ? (
        <Text variant="error" style={styles.avatarError}>
          {avatarError}
        </Text>
      ) : null}
      <Popover
        accessibilityLabel="Cerrar menú de foto"
        anchorRef={anchorRef}
        onClose={() => setMenuOpen(false)}
        visible={menuOpen}
        testID="profile-avatar-popover">
        <View style={styles.menu} testID="profile-avatar-menu">
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Elegir foto de perfil"
            style={[
              styles.menuOption,
              styles.menuPrimaryOption,
              hoveredAction === 'pick' && styles.menuPrimaryOptionHover,
            ]}
            onPress={() => void handlePickImage()}
            onHoverIn={() => setHoveredAction('pick')}
            onHoverOut={() => setHoveredAction(null)}>
            <Text variant="body" style={styles.menuPrimaryText}>
              Cambiar foto
            </Text>
          </Pressable>
          {onEditCrop ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Ajustar recorte del ícono"
              testID="server-icon-edit-crop"
              style={[
                styles.menuOption,
                styles.menuSecondaryOption,
                hoveredAction === 'crop' && styles.menuSecondaryOptionHover,
              ]}
              onPress={() => {
                setMenuOpen(false);
                onEditCrop();
              }}
              onHoverIn={() => setHoveredAction('crop')}
              onHoverOut={() => setHoveredAction(null)}>
              <Text variant="body">Ajustar recorte</Text>
            </Pressable>
          ) : null}
          {hasCustomPhoto ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Eliminar foto de perfil"
              style={[
                styles.menuOption,
                styles.menuSecondaryOption,
                hoveredAction === 'remove' && styles.menuSecondaryOptionHover,
              ]}
              onPress={() => {
                onRemoveAvatar();
                setMenuOpen(false);
              }}
              onHoverIn={() => setHoveredAction('remove')}
              onHoverOut={() => setHoveredAction(null)}>
              <Text variant="body" style={styles.menuDangerText}>
                Eliminar foto
              </Text>
            </Pressable>
          ) : (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Eliminar foto de perfil"
              accessibilityState={{disabled: true}}
              disabled
              style={[styles.menuOption, styles.menuSecondaryOption]}>
              <Text variant="body" style={styles.menuDisabledText}>
                Eliminar foto
              </Text>
            </Pressable>
          )}
        </View>
      </Popover>
    </>
  );
}

const styles = StyleSheet.create({
  avatarContainer: {
    alignItems: 'center',
    position: 'relative',
  },
  avatarAnchor: {
    width: 96,
    height: 96,
  },
  avatarButton: {
    alignItems: 'center',
    gap: spacing.xs,
  },
  avatarImage: {
    width: 96,
    height: 96,
    position: 'relative',
  },
  hoverOverlay: {
    position: 'absolute',
    left: 0,
    right: 0,
    top: 0,
    bottom: 0,
    backgroundColor: colors.overlay,
    borderRadius: 48,
    justifyContent: 'center',
    alignItems: 'center',
    zIndex: 2,
    pointerEvents: 'none',
  },
  hoverText: {
    color: colors.textPrimary,
    fontWeight: '600',
  },
  avatarError: {
    textAlign: 'center',
    minHeight: spacing.sm,
    justifyContent: 'center',
  },
  menu: {
    gap: spacing.xs,
    padding: spacing.xs,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
    minWidth: 160,
  },
  menuOption: {
    minHeight: 40,
    paddingVertical: spacing.xs,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
    justifyContent: 'center',
  },
  menuPrimaryOption: {
    backgroundColor: colors.accent,
    borderWidth: 1,
    borderColor: colors.accent,
  },
  menuPrimaryOptionHover: {
    opacity: 0.8,
  },
  menuPrimaryText: {
    color: colors.accentText,
    fontWeight: '700',
  },
  menuSecondaryOption: {
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  menuSecondaryOptionHover: {
    borderColor: colors.danger,
  },
  menuDangerText: {
    color: colors.danger,
  },
  menuDisabledText: {
    color: colors.textMuted,
  },
});
