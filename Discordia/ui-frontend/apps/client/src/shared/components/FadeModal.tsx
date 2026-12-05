import {useEffect, type ReactNode} from 'react';
import {Modal, Platform, StyleSheet, View} from 'react-native';
import Animated, {FadeIn} from 'react-native-reanimated';

import {
  FeedbackToast,
  ModalBackdrop,
  type FeedbackToastProps,
} from '@discordia/design-system';

/** Toast local que se muestra dentro del Modal, por encima de su contenido. */
export type FadeModalFeedback = Omit<FeedbackToastProps, 'visible'>;

type FadeModalProps = {
  visible: boolean;
  onClose: () => void;
  children: ReactNode;
  testID?: string;
  backdropTestID?: string;
  blurred?: boolean;
  dimOpacity?: number;
  /** Desactivar al cambiar entre superficies para no revelar el modal inferior. */
  animated?: boolean;
  /**
   * El toast global de `ToastProvider` queda debajo de un Modal de React
   * Native; los errores propios del modal se muestran con este toast local.
   */
  feedback?: FadeModalFeedback | null;
};

export function FadeModal({
  visible,
  onClose,
  children,
  testID,
  backdropTestID,
  blurred = true,
  dimOpacity,
  animated = true,
  feedback,
}: FadeModalProps) {
  useEffect(() => {
    if (!visible || Platform.OS !== 'web') return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [onClose, visible]);

  return (
    <Modal
      visible={visible}
      transparent
      animationType="none"
      onRequestClose={onClose}
      statusBarTranslucent>
      <View style={styles.overlay}>
        <ModalBackdrop
          testID={backdropTestID}
          blurred={blurred}
          dimOpacity={dimOpacity}
          accessibilityLabel="Cerrar"
          onPress={onClose}
        />
        <Animated.View
          testID={testID}
          entering={animated ? FadeIn.duration(200) : undefined}
          style={styles.content}>
          {children}
        </Animated.View>
        {feedback ? <FeedbackToast visible {...feedback} /> : null}
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  overlay: {
    flex: 1,
    alignItems: 'center',
    justifyContent: 'center',
  },
  content: {
    alignItems: 'center',
    // Por encima del backdrop (zIndex 1) para recibir los toques: en web la
    // capa de oscurecimiento pinta por encima de lo que venga después sin
    // zIndex propio, y tocar adentro del modal cerraría el modal.
    zIndex: 2,
  },
});
