import {useContext, useEffect} from 'react';
import {Pressable, StyleSheet, View} from 'react-native';
import {SafeAreaInsetsContext} from 'react-native-safe-area-context';
import Animated, {FadeIn, FadeOut} from 'react-native-reanimated';

import {
  colors,
  fontSizes,
  fontWeights,
  minTouchTarget,
  radii,
  spacing,
} from '../tokens';
import {Icon} from './icons/Icon';

/** Tono del toast: informa un error o una confirmación. */
export type FeedbackToastTone = 'error' | 'success';

export type FeedbackToastProps = {
  visible: boolean;
  message: string;
  tone?: FeedbackToastTone;
  durationMs?: number;
  instantDismiss?: boolean;
  onDismiss: () => void;
  testID?: string;
};

export function FeedbackToast({
  visible,
  message,
  tone = 'error',
  durationMs = 4000,
  instantDismiss = false,
  onDismiss,
  testID,
}: FeedbackToastProps) {
  const isSuccess = tone === 'success';
  const statusColor = isSuccess ? colors.success : colors.danger;

  // SafeAreaInsetsContext es null fuera de SafeAreaProvider (p. ej. en tests);
  // en ese caso se usa 0 para no romper el render.
  const insets = useContext(SafeAreaInsetsContext);
  const topInset = insets?.top ?? 0;

  useEffect(() => {
    if (!visible) return undefined;

    const timeout = setTimeout(onDismiss, durationMs);
    return () => clearTimeout(timeout);
  }, [durationMs, message, onDismiss, visible]);

  return (
    <View style={[styles.overlay, {top: topInset + spacing.sm}]}>
      {visible ? (
        <Animated.View
          entering={FadeIn.duration(200)}
          exiting={instantDismiss ? undefined : FadeOut.duration(150)}
          testID={testID}
          accessibilityRole="alert"
          accessibilityLiveRegion="polite"
          style={[
            styles.toast,
            {
              backgroundColor: isSuccess
                ? colors.successSurface
                : colors.dangerSurface,
            },
          ]}>
          <View
            accessibilityRole="image"
            accessibilityLabel={isSuccess ? 'Éxito' : 'Error'}
            style={[styles.statusIcon, {backgroundColor: statusColor}]}>
            <Icon
              name={isSuccess ? 'checkCircle' : 'errorOutline'}
              color={colors.background}
              width={18}
              height={18}
            />
          </View>
          <View style={styles.messageContainer}>
            <View style={[styles.statusBar, {backgroundColor: statusColor}]} />
            <Animated.Text
              style={[styles.message, {color: statusColor}]}
              numberOfLines={3}>
              {message}
            </Animated.Text>
          </View>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel="Cerrar notificación"
            onPress={onDismiss}
            style={({pressed}) => [
              styles.closeButton,
              pressed && styles.closeButtonPressed,
            ]}>
            <Icon
              name="close"
              color={colors.textMuted}
              width={18}
              height={18}
            />
          </Pressable>
        </Animated.View>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  overlay: {
    position: 'absolute',
    left: spacing.md,
    right: spacing.md,
    // Por encima de FormModal (zIndex 100) y de cualquier overlay de pantalla.
    // El backgroundColor transparente evita que la elevation proyecte sombra.
    zIndex: 1000,
    elevation: 1000,
    alignItems: 'center',
    pointerEvents: 'box-none',
  },
  toast: {
    width: '100%',
    maxWidth: 480,
    minHeight: 64,
    flexDirection: 'row',
    alignItems: 'center',
    borderColor: colors.divider,
    borderWidth: 1,
    borderRadius: radii.md,
    paddingLeft: spacing.md,
    paddingRight: spacing.xs,
    paddingVertical: spacing.sm,
    gap: spacing.md,
    elevation: 8,
    boxShadow: '0px 4px 12px rgba(0, 0, 0, 0.28)',
  },
  statusIcon: {
    width: 32,
    height: 32,
    borderRadius: radii.md,
    alignItems: 'center',
    justifyContent: 'center',
  },
  messageContainer: {
    flex: 1,
    flexDirection: 'row',
    alignItems: 'stretch',
    gap: spacing.sm,
  },
  statusBar: {
    width: 2,
    borderRadius: 1,
  },
  message: {
    flex: 1,
    fontSize: fontSizes.body,
    fontWeight: fontWeights.medium,
    lineHeight: 20,
  },
  closeButton: {
    width: minTouchTarget,
    height: minTouchTarget,
    borderRadius: radii.sm,
    alignItems: 'center',
    justifyContent: 'center',
  },
  closeButtonPressed: {
    backgroundColor: colors.iconButtonPress,
  },
  icon: {
    fontSize: 12,
    fontWeight: '700',
    lineHeight: 16,
  },
});
