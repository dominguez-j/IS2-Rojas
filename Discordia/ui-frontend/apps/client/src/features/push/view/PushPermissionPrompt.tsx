import {StyleSheet, View} from 'react-native';

import {
  DiscordiaMascot,
  FormModal,
  PrimaryButton,
  SecondaryButton,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

import type {PushRegistrationState} from '../viewmodel/usePushRegistration';

export function PushPermissionPrompt({
  registration,
  simulated = false,
  device = false,
}: {
  registration: PushRegistrationState;
  simulated?: boolean;
  device?: boolean;
}) {
  const visible =
    registration.status === 'prompt' || registration.status === 'error';
  if (!visible) return null;

  return (
    <FormModal
      closeLabel="Cerrar activación de notificaciones"
      onClose={registration.dismiss}>
      <View style={styles.content}>
        {device ? (
          <View style={styles.mascot}>
            <DiscordiaMascot size={48} />
          </View>
        ) : null}
        <Text variant="title">Activar notificaciones</Text>
        <Text variant="body">
          {simulated
            ? 'Probá el permiso y el registro por cuenta. La simulación no envía avisos.'
            : 'Recibí avisos de mensajes nuevos aunque Discordia no esté en primer plano.'}
        </Text>
        {registration.status === 'error' ? (
          <Text variant="body" style={styles.error} accessibilityRole="alert">
            {simulated
              ? 'No pudimos registrar este dispositivo en la simulación. Intentá nuevamente.'
              : device
                ? 'No pudimos activar las notificaciones en este dispositivo. Intentá de nuevo.'
                : 'No pudimos activar las notificaciones en este navegador. Intentá de nuevo en unos minutos.'}
          </Text>
        ) : null}
        <View style={styles.actions}>
          <SecondaryButton title="Ahora no" onPress={registration.dismiss} />
          <PrimaryButton
            title="Activar"
            onPress={() => void registration.enable()}
          />
        </View>
      </View>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  content: {width: '100%', gap: spacing.md},
  mascot: {alignSelf: 'center'},
  actions: {gap: spacing.sm},
  error: {color: colors.danger},
});
