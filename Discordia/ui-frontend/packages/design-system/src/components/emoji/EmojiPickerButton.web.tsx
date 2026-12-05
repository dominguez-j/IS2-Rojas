import {useRef, useState} from 'react';
import {Pressable, StyleSheet, View, useWindowDimensions} from 'react-native';
import Animated, {FadeIn} from 'react-native-reanimated';

import {colors, radii, spacing} from '../../tokens';
import {preserveFocusProps} from '../preserveFocusProps';
import {Popover} from '../overlay/Popover';
import {Icon} from '../icons/Icon';
import {EmojiMenuContent} from './EmojiMenuContent';
import type {CustomEmojiOption} from './EmojiMenuContent';

export type EmojiPickerButtonProps = {
  /** Se ejecuta con el emoji elegido; el menú sigue abierto para elegir más. */
  onSelect: (emoji: string) => void;
  /** Emojis con imagen que se suman al menú (ver `EmojiMenuContent`). */
  customEmojis?: readonly CustomEmojiOption[];
  /** Accesibilidad del botón que despliega el menú. */
  accessibilityLabel?: string;
  /** Foco del buscador (para no cerrar ediciones que lo contienen). */
  onSearchFocus?: () => void;
  onSearchBlur?: () => void;
  /** Avisa al abrir/cerrar (para controles que dependan del estado del menú). */
  onOpenChange?: (open: boolean) => void;
  /** Control externo del menú, por ejemplo para cerrarlo desde el modal padre. */
  open?: boolean;
};

/**
 * Variante web: el panel aparece por encima del botón, sin oscurecer la ventana.
 * Difiere de la versión mobile (bottomSheet).
 */
export function EmojiPickerButton({
  onSelect,
  customEmojis,
  accessibilityLabel = 'Insertar emoji',
  onSearchFocus,
  onSearchBlur,
  onOpenChange,
  open: controlledOpen,
}: EmojiPickerButtonProps) {
  const {width: windowWidth, height: windowHeight} = useWindowDimensions();
  const [internalOpen, setInternalOpen] = useState(false);
  const open = controlledOpen ?? internalOpen;
  const toggleRef = useRef<View>(null);

  const menuWidth = Math.min(360, windowWidth - 32, windowWidth * 0.9);

  const requestOpen = (nextOpen: boolean) => {
    if (controlledOpen === undefined) setInternalOpen(nextOpen);
    onOpenChange?.(nextOpen);
  };

  const closeMenu = () => {
    requestOpen(false);
  };

  const toggleMenu = () => {
    if (open) {
      closeMenu();
      return;
    }
    requestOpen(true);
  };

  return (
    <View style={styles.container} {...preserveFocusProps}>
      <View ref={toggleRef} collapsable={false}>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel={accessibilityLabel}
          accessibilityState={{expanded: open}}
          style={({pressed}) => [
            styles.toggleButton,
            open && styles.toggleButtonOpen,
            pressed && styles.toggleButtonPressed,
          ]}
          onPress={toggleMenu}>
          <Icon
            name="emoji"
            color={colors.textPrimary}
            width={20}
            height={20}
          />
        </Pressable>
      </View>
      <Popover
        accessibilityLabel="Cerrar menú de emojis"
        anchorRef={toggleRef}
        onClose={closeMenu}
        visible={open}
        placement="top"
        alignment="right"
        testID="emoji-popover">
        <Animated.View
          testID="emoji-popup-panel"
          entering={FadeIn.duration(200)}
          style={[
            styles.popup,
            {
              transform: [{translateY: -spacing.sm}],
              width: menuWidth,
              maxWidth: windowWidth - 24,
              maxHeight: windowHeight - 32,
            },
          ]}>
          <EmojiMenuContent
            onSelect={onSelect}
            customEmojis={customEmojis}
            onSearchFocus={onSearchFocus}
            onSearchBlur={onSearchBlur}
            autoFocusSearch
            showPreview
          />
        </Animated.View>
      </Popover>
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    position: 'relative',
    flexDirection: 'row',
    alignItems: 'center',
  },
  toggleButton: {
    width: 36,
    height: 36,
    justifyContent: 'center',
    alignItems: 'center',
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    backgroundColor: colors.input,
  },
  toggleButtonOpen: {
    borderColor: colors.accent,
    backgroundColor: colors.iconButtonHover,
  },
  toggleButtonPressed: {
    opacity: 0.72,
  },
  popup: {
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.divider,
    borderRadius: radii.sm,
    overflow: 'hidden',
  },
});
