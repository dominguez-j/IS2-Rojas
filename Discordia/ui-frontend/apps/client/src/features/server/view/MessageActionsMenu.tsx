import {useRef, useState} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';

import {
  Icon,
  Popover,
  Text,
  colors,
  radii,
  spacing,
} from '@discordia/design-system';

/** Lado del disparador; `MessageList` lo usa para centrarlo con la línea del mensaje. */
export const MESSAGE_ACTIONS_SIZE = 32;

type MessageActionsMenuProps = {
  messageId: string;
  /** Se acota al alto del bloque del mensaje, hasta MESSAGE_ACTIONS_SIZE. */
  size?: number;
  /** Editar es solo para mensajes propios. */
  canEdit: boolean;
  /** Eliminar: propios y ajenos con `manage_messages` (o propietario). */
  canDelete: boolean;
  /** Reportar mensajes ajenos a los moderadores. */
  canReport: boolean;
  onEdit: () => void;
  onDelete: () => void;
  onReport: () => void;
  /** Avisa al View que el menú se abrió o cerró, para mantener visible el disparador. */
  onOpenChange?: (open: boolean) => void;
  /**
   * Abre o cierra el menú desde afuera (en mobile, al mantener apretado el mensaje). Sin este
   * prop el menú se maneja solo con su disparador.
   */
  open?: boolean;
};

/**
 * Menú de 3 puntos de una fila de mensaje. El disparador tiene el tamaño justo
 * para no tapar el texto; las opciones dependen de los permisos y el caller no
 * lo renderiza si no hay ninguna.
 */
export function MessageActionsMenu({
  messageId,
  size = MESSAGE_ACTIONS_SIZE,
  canEdit,
  canDelete,
  canReport,
  onEdit,
  onDelete,
  onReport,
  onOpenChange,
  open: controlledOpen,
}: MessageActionsMenuProps) {
  const [uncontrolledOpen, setOpen] = useState(false);
  const open = controlledOpen ?? uncontrolledOpen;
  const buttonRef = useRef<View>(null);

  const setOpenState = (next: boolean) => {
    setOpen(next);
    onOpenChange?.(next);
  };

  const choose = (action: () => void) => {
    setOpenState(false);
    action();
  };

  return (
    <>
      <View ref={buttonRef} collapsable={false}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Opciones del mensaje"
          accessibilityState={{expanded: open}}
          testID={`message-actions-${messageId}`}
          style={({pressed}) => [
            styles.trigger,
            {
              width: Math.min(size, MESSAGE_ACTIONS_SIZE),
              height: Math.min(size, MESSAGE_ACTIONS_SIZE),
            },
            open && styles.triggerOpen,
            pressed && styles.triggerPressed,
          ]}
          onPress={() => setOpenState(!open)}>
          <Icon
            name="moreHoriz"
            color={colors.textMuted}
            width={18}
            height={18}
          />
        </Pressable>
      </View>
      <Popover
        accessibilityLabel="Cerrar opciones del mensaje"
        anchorRef={buttonRef}
        visible={open}
        onClose={() => setOpenState(false)}
        placement="bottom"
        alignment="right"
        testID={`message-actions-menu-${messageId}`}>
        <View style={styles.menu}>
          {canEdit ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Editar mensaje"
              style={({pressed}) => [
                styles.option,
                pressed && styles.optionPressed,
              ]}
              onPress={() => choose(onEdit)}>
              <Icon
                name="edit"
                color={colors.textPrimary}
                width={16}
                height={16}
              />
              <Text variant="body" style={styles.optionLabel}>
                Editar
              </Text>
            </Pressable>
          ) : null}
          {canDelete ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Eliminar mensaje"
              style={({pressed}) => [
                styles.option,
                pressed && styles.optionPressed,
              ]}
              onPress={() => choose(onDelete)}>
              <Icon
                name="delete"
                color={colors.danger}
                width={16}
                height={16}
              />
              <Text variant="body" style={styles.optionDanger}>
                Eliminar
              </Text>
            </Pressable>
          ) : null}
          {canReport ? (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Reportar mensaje"
              style={({pressed}) => [
                styles.option,
                pressed && styles.optionPressed,
              ]}
              onPress={() => choose(onReport)}>
              <Icon
                name="errorOutline"
                color={colors.textPrimary}
                width={16}
                height={16}
              />
              <Text variant="body" style={styles.optionLabel}>
                Reportar
              </Text>
            </Pressable>
          ) : null}
        </View>
      </Popover>
    </>
  );
}

const styles = StyleSheet.create({
  trigger: {
    // Compacto a propósito: la barra vieja de dos botones tapaba el texto.
    width: MESSAGE_ACTIONS_SIZE,
    height: MESSAGE_ACTIONS_SIZE,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.sm,
  },
  triggerOpen: {
    backgroundColor: colors.iconButtonHover,
  },
  triggerPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  menu: {
    minWidth: 168,
    padding: spacing.xs,
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
    overflow: 'hidden',
  },
  option: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: spacing.sm,
    minHeight: 36,
    paddingHorizontal: spacing.sm,
    borderRadius: radii.sm,
  },
  optionPressed: {
    backgroundColor: colors.iconButtonHover,
  },
  optionLabel: {
    fontSize: 14,
  },
  optionDanger: {
    color: colors.danger,
    fontSize: 14,
  },
});
