import {Pressable, StyleSheet, View} from 'react-native';

import {DEFAULT_AVATAR_FALLBACK_COLOR} from '@discordia/contracts';
import {
  Avatar,
  Text,
  colors,
  minTouchTarget,
  radii,
  spacing,
} from '@discordia/design-system';

import {FadeModal} from '../../../shared/components/FadeModal';
import {usePublicProfileSummary} from '../../../shared/profile/ProfileProvider';
import {usePrivateCalls} from '../viewmodel/usePrivateCalls';

/**
 * Llamada privada entrante que está sonando. Es un overlay global (lo monta
 * `VoiceProvider`), así que suena en cualquier pantalla y no solo en la
 * conversación de quien llama. Tocar afuera o back no hace nada: un toque
 * accidental no debe cortar la llamada. Si nadie elige, el servidor la da por
 * perdida a los 30 s y el overlay se va solo.
 */
const ignoreDismiss = () => {};

export function IncomingCallModal() {
  const {phase, incoming, accept, reject} = usePrivateCalls();
  // Fuera de `ProfileProvider` no hay resumen público: se muestra el username.
  const summary = usePublicProfileSummary(incoming?.caller);
  if (phase !== 'incoming' || !incoming) return null;

  const name = summary?.alias || incoming.caller;

  return (
    <FadeModal
      visible
      onClose={ignoreDismiss}
      testID="incoming-call-modal"
      backdropTestID="incoming-call-modal-backdrop">
      <View style={styles.card}>
        <Avatar
          label={name.trim().slice(0, 1).toUpperCase()}
          color={summary?.fallbackColor ?? DEFAULT_AVATAR_FALLBACK_COLOR}
          uri={summary?.thumbnailUri ?? null}
          crop={summary?.avatarCrop ?? null}
          size={88}
          testID="incoming-call-avatar"
        />
        <Text variant="title" numberOfLines={1} style={styles.center}>
          {name}
        </Text>
        <Text variant="muted" style={styles.center}>
          {incoming.video ? 'Videollamada entrante' : 'Te está llamando'}
        </Text>

        {incoming.video ? (
          // Los botones van a todo el ancho: "Aceptar sin video" no entra en media fila sin partirse.
          <>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Aceptar con video"
              style={({pressed}) => [
                styles.wideAction,
                styles.accept,
                pressed && styles.pressed,
              ]}
              onPress={() => void accept({video: true})}>
              <Text variant="button">Aceptar con video</Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Aceptar sin video"
              style={({pressed}) => [
                styles.wideAction,
                styles.secondary,
                pressed && styles.pressed,
              ]}
              onPress={() => void accept({video: false})}>
              <Text variant="button" style={styles.secondaryText}>
                Aceptar sin video
              </Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Rechazar"
              style={({pressed}) => [
                styles.wideAction,
                styles.reject,
                pressed && styles.pressed,
              ]}
              onPress={() => void reject()}>
              <Text variant="button" style={styles.rejectText}>
                Rechazar
              </Text>
            </Pressable>
          </>
        ) : (
          <View style={styles.row}>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Rechazar"
              style={({pressed}) => [
                styles.action,
                styles.reject,
                pressed && styles.pressed,
              ]}
              onPress={() => void reject()}>
              <Text variant="button" style={styles.rejectText}>
                Rechazar
              </Text>
            </Pressable>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel="Aceptar"
              style={({pressed}) => [
                styles.action,
                styles.accept,
                pressed && styles.pressed,
              ]}
              onPress={() => void accept({video: false})}>
              <Text variant="button">Aceptar</Text>
            </Pressable>
          </View>
        )}
      </View>
    </FadeModal>
  );
}

const styles = StyleSheet.create({
  // Ancho fijo con tope: en un teléfono de 375px el tope manda y no hay desborde.
  card: {
    width: 360,
    maxWidth: '92%',
    alignItems: 'center',
    gap: spacing.md,
    padding: spacing.xl,
    backgroundColor: colors.card,
    borderRadius: radii.md,
    borderWidth: 1,
    borderColor: colors.divider,
    zIndex: 1,
  },
  center: {
    textAlign: 'center',
    maxWidth: '100%',
  },
  row: {
    alignSelf: 'stretch',
    flexDirection: 'row',
    gap: spacing.md,
  },
  action: {
    flex: 1,
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    paddingHorizontal: spacing.md,
  },
  reject: {
    backgroundColor: colors.danger,
  },
  rejectText: {
    color: colors.textPrimary,
  },
  accept: {
    backgroundColor: colors.success,
  },
  wideAction: {
    alignSelf: 'stretch',
    minHeight: minTouchTarget,
    alignItems: 'center',
    justifyContent: 'center',
    borderRadius: radii.md,
    paddingHorizontal: spacing.md,
  },
  secondary: {
    backgroundColor: colors.input,
    borderWidth: 1,
    borderColor: colors.divider,
  },
  secondaryText: {
    color: colors.textPrimary,
  },
  pressed: {
    opacity: 0.8,
  },
});
