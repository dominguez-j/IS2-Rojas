import {useRef, useState} from 'react';
import {
  Keyboard,
  Modal,
  Pressable,
  StyleSheet,
  View,
  useWindowDimensions,
} from 'react-native';
import Animated, {SlideInDown} from 'react-native-reanimated';

import {colors, radii} from '../../tokens';
import {preserveFocusProps} from '../preserveFocusProps';
import {ModalBackdrop} from '../overlay/ModalBackdrop';
import {Popover} from '../overlay/Popover';
import {Icon} from '../icons/Icon';
import {EmojiMenuContent} from './EmojiMenuContent';
import type {CustomEmojiOption} from './EmojiMenuContent';

/** Por debajo de este ancho de ventana el menú se abre como teclado. */
const MOBILE_BREAKPOINT = 520;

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
  /** Posición del menú con respecto al botón. */
  menuPlacement?: 'top' | 'bottom';
  /** Alineación del menú con respecto al botón. */
  menuAlignment?: 'left' | 'right';
  /**
   * Presentación del menú:
   * - `popover` (desktop): anclado al botón, cerrado tocando afuera.
   * - `bottomSheet`: panel inferior a todo el ancho estilo teclado de emojis,
   *   con backdrop para cerrar.
   * - `inline`: solo alterna el estado; el caller renderiza `EmojiMenuContent`
   *   en su propio layout (p. ej. debajo del input para achicar el chat).
   * - `auto` (default): `bottomSheet` en ventanas angostas (< 520 px) y
   *   `popover` en el resto.
   */
  presentation?: 'auto' | 'popover' | 'bottomSheet' | 'inline';
  /** Control externo del menú, por ejemplo para cerrarlo desde el modal padre. */
  open?: boolean;
};

/**
 * Botón que despliega el selector de emojis y notifica la selección.
 *
 * La lógica del panel (buscador, categorías y grilla sobre el catálogo
 * completo) vive en `EmojiMenuContent`; este componente solo gestiona el
 * estado abierto/cerrado y el contenedor según `presentation`. Los glifos se
 * renderizan con la fuente de emojis nativa de cada sistema operativo.
 *
 * Al abrir en `bottomSheet` o `inline` se descarta el teclado del sistema
 * para que el panel lo reemplace, como un teclado de emojis.
 */
export function EmojiPickerButton({
  onSelect,
  customEmojis,
  accessibilityLabel = 'Insertar emoji',
  onSearchFocus,
  onSearchBlur,
  onOpenChange,
  menuPlacement = 'bottom',
  menuAlignment = 'right',
  presentation = 'auto',
  open: controlledOpen,
}: EmojiPickerButtonProps) {
  const {width: windowWidth, height: windowHeight} = useWindowDimensions();
  const [internalOpen, setInternalOpen] = useState(false);
  const open = controlledOpen ?? internalOpen;
  const toggleRef = useRef<View>(null);

  const isSheet =
    presentation === 'bottomSheet' ||
    (presentation === 'auto' && windowWidth < MOBILE_BREAKPOINT);
  const isInline = presentation === 'inline';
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

    // En modo teclado el panel reemplaza al teclado del sistema.
    if (isSheet || isInline) Keyboard.dismiss();
    requestOpen(true);
  };

  const menuContent = (
    <EmojiMenuContent
      onSelect={onSelect}
      customEmojis={customEmojis}
      onSearchFocus={onSearchFocus}
      onSearchBlur={onSearchBlur}
      autoFocusSearch={!isSheet}
      style={
        isSheet
          ? styles.sheetMenu
          : {
              width: menuWidth,
              maxWidth: windowWidth - 24,
              maxHeight: windowHeight - 32,
            }
      }
    />
  );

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
      {isInline ? null : isSheet ? (
        <Modal
          visible={open}
          transparent
          animationType="none"
          statusBarTranslucent
          onRequestClose={closeMenu}>
          <View style={styles.sheetOverlay}>
            <ModalBackdrop
              testID="emoji-sheet-backdrop"
              blurred={false}
              accessibilityLabel="Cerrar menú de emojis"
              onPress={closeMenu}
            />
            <Animated.View
              entering={SlideInDown.duration(200)}
              style={styles.sheetHost}>
              {menuContent}
            </Animated.View>
          </View>
        </Modal>
      ) : (
        <Popover
          accessibilityLabel="Cerrar menú de emojis"
          anchorRef={toggleRef}
          onClose={closeMenu}
          visible={open}
          placement={menuPlacement}
          alignment={menuAlignment}
          testID="emoji-popover">
          {menuContent}
        </Popover>
      )}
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
  sheetOverlay: {
    flex: 1,
    justifyContent: 'flex-end',
  },
  sheetHost: {
    width: '100%',
    maxHeight: '60%',
    overflow: 'hidden',
    // Por encima del backdrop (zIndex 1) para recibir los toques.
    zIndex: 2,
    elevation: 2,
  },
  sheetMenu: {
    width: '100%',
    borderTopLeftRadius: radii.md,
    borderTopRightRadius: radii.md,
    borderBottomLeftRadius: 0,
    borderBottomRightRadius: 0,
    borderBottomWidth: 0,
    borderLeftWidth: 0,
    borderRightWidth: 0,
  },
});
