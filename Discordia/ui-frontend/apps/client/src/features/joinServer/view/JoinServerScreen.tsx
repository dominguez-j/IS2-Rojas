import {useCallback, useEffect} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  AuthScreenLayout,
  PrimaryButton,
  SecondaryButton,
  spacing,
  useToast,
} from '@discordia/design-system';

import type {JoinServerRepository} from '../model/JoinServerRepository';
import {useJoinServerViewModel} from '../viewmodel/useJoinServerViewModel';

/**
 * Destino del link de invitación (`/invite/[token]`). La ruta es pública para
 * que el link no se pierda si se abre sin sesión: en ese caso ofrece iniciar
 * sesión y el login vuelve acá.
 */
export function JoinServerScreen({
  token,
  isAuthenticated,
  repository,
  onJoined,
  onLogin,
  onDismiss,
}: {
  token: string;
  isAuthenticated: boolean;
  repository: JoinServerRepository;
  onJoined: (serverId: string) => void;
  onLogin: () => void;
  onDismiss: () => void;
}) {
  const {join, isJoining, error, setError} = useJoinServerViewModel({
    token,
    repository,
    onJoined,
  });
  const {showToast} = useToast();

  const handleErrorDismiss = useCallback(() => {
    setError(null);
  }, [setError]);

  useEffect(() => {
    if (error) {
      showToast({
        message: error,
        testID: 'join-server-error',
        onDismiss: handleErrorDismiss,
      });
    }
  }, [error, showToast, handleErrorDismiss]);

  if (!isAuthenticated) {
    return (
      <AuthScreenLayout
        title="Te invitaron a un servidor"
        subtitle="Iniciá sesión para aceptar la invitación.">
        <View style={styles.actions}>
          <PrimaryButton
            title="Iniciar sesión"
            onPress={onLogin}
            testID="join-server-login-button"
          />
        </View>
      </AuthScreenLayout>
    );
  }

  return (
    <AuthScreenLayout
      title="Te invitaron a un servidor"
      subtitle="Aceptá la invitación para unirte y ver sus canales.">
      <View style={styles.actions}>
        <PrimaryButton
          title="Aceptar invitación"
          onPress={() => void join()}
          loading={isJoining}
          disabled={isJoining}
          testID="join-server-accept-button"
        />
        <SecondaryButton
          title="Ahora no"
          onPress={onDismiss}
          disabled={isJoining}
        />
      </View>
    </AuthScreenLayout>
  );
}

const styles = StyleSheet.create({
  actions: {
    gap: spacing.md,
  },
});
