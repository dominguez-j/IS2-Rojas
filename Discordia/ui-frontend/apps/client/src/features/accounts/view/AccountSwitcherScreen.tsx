import {useEffect, useRef, useState} from 'react';
import {Platform, Pressable, StyleSheet, View} from 'react-native';
import {DeviceAccountError, type DeviceAccount} from '@discordia/contracts';
import {
  colors,
  CustomScroll,
  FormModal,
  minTouchTarget,
  radii,
  SecondaryButton,
  spacing,
  Text,
} from '@discordia/design-system';

type Props = {
  accounts: DeviceAccount[];
  accountLimit: number | null;
  unavailable: boolean;
  currentUsername: string | null;
  currentAlias?: string;
  onSelect: (username: string) => Promise<void>;
  onRemove: (username: string) => Promise<void>;
  onAdd: () => void;
  onReload: () => Promise<void>;
  onClose: () => void;
};

function operationError(error: unknown, fallback: string) {
  if (error instanceof Error && error.name === 'AbortError') return null;
  return error instanceof DeviceAccountError ? error.message : fallback;
}

export function AccountSwitcherScreen({
  accounts,
  accountLimit,
  unavailable,
  currentUsername,
  currentAlias,
  onSelect,
  onRemove,
  onAdd,
  onReload,
  onClose,
}: Props) {
  const [pending, setPending] = useState<string | null>(null);
  const [confirming, setConfirming] = useState<string | null>(null);
  const [removing, setRemoving] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const attemptRef = useRef(0);
  const full = accountLimit !== null && accounts.length >= accountLimit;

  useEffect(() => {
    if (Platform.OS !== 'web') return;
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    document.addEventListener('keydown', closeOnEscape);
    return () => document.removeEventListener('keydown', closeOnEscape);
  }, [onClose]);

  const select = async (username: string) => {
    const attempt = ++attemptRef.current;
    setMessage(null);
    setPending(username);
    try {
      await onSelect(username);
    } catch (error) {
      if (attemptRef.current === attempt)
        setMessage(
          operationError(
            error,
            'No se pudo cambiar de cuenta. Intentá de nuevo.',
          ),
        );
    } finally {
      if (attemptRef.current === attempt) setPending(null);
    }
  };

  const remove = async (username: string) => {
    setMessage(null);
    setRemoving(true);
    try {
      await onRemove(username);
      setConfirming(null);
    } catch (error) {
      setMessage(
        operationError(
          error,
          'No se confirmó el retiro. Actualizá la lista antes de reintentar.',
        ),
      );
    } finally {
      setRemoving(false);
    }
  };

  return (
    <FormModal closeLabel="Cerrar selector de cuentas" onClose={onClose}>
      <Text variant="title" accessibilityRole="header" style={styles.title}>
        Cambiar de cuenta
      </Text>
      {accountLimit !== null ? (
        <Text variant="muted">
          {accounts.length} de {accountLimit} cuentas guardadas
        </Text>
      ) : null}
      <CustomScroll
        testID="device-accounts-scroll"
        contentSized
        style={styles.scroll}
        contentContainerStyle={styles.list}>
        {accounts.length === 0 && !unavailable ? (
          <Text variant="muted">No hay cuentas guardadas.</Text>
        ) : null}
        {accounts.map(({username, sessionState}) => {
          const active = currentUsername === username;
          const closing = sessionState === 'removing';
          return (
            <View key={username} style={styles.row}>
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={
                  active
                    ? `${username}, cuenta activa`
                    : `Seleccionar ${username}`
                }
                accessibilityState={{
                  selected: active,
                  disabled: active || closing || removing,
                  busy: pending === username,
                }}
                disabled={active || closing || removing}
                onPress={() => void select(username)}
                style={({pressed}) => [
                  styles.account,
                  active && styles.active,
                  pressed && styles.pressed,
                ]}>
                <Text variant="body" numberOfLines={1}>
                  {active && currentAlias ? currentAlias : username}
                </Text>
                {active && currentAlias && currentAlias !== username ? (
                  <Text variant="muted" numberOfLines={1}>
                    {username}
                  </Text>
                ) : null}
                <Text variant="muted" numberOfLines={1}>
                  {pending === username
                    ? 'Cambiando…'
                    : closing
                      ? 'Retiro pendiente'
                      : active
                        ? 'Activa'
                        : sessionState === 'reauth_required'
                          ? 'Requiere iniciar sesión'
                          : 'Disponible'}
                </Text>
              </Pressable>
              <SecondaryButton
                compact
                title="Quitar"
                accessibilityLabel={`Quitar ${username} de esta instalación`}
                disabled={Boolean(pending) || removing}
                onPress={() => setConfirming(username)}
              />
            </View>
          );
        })}
      </CustomScroll>
      {confirming ? (
        <View style={styles.confirm}>
          <Text variant="body">¿Quitar {confirming} de esta instalación?</Text>
          <View style={styles.actions}>
            <SecondaryButton
              compact
              title={removing ? 'Quitando…' : 'Confirmar retiro'}
              textColor={colors.danger}
              disabled={removing}
              onPress={() => void remove(confirming)}
            />
            <SecondaryButton
              compact
              title="Cancelar retiro"
              disabled={removing}
              onPress={() => setConfirming(null)}
            />
          </View>
        </View>
      ) : null}
      {message ? (
        <Text variant="body" accessibilityRole="alert" style={styles.error}>
          {message}
        </Text>
      ) : null}
      {unavailable ? (
        <SecondaryButton
          title="Actualizar cuentas"
          onPress={() => {
            setMessage(null);
            void onReload().catch(error =>
              setMessage(
                operationError(error, 'No se pudo actualizar la lista.'),
              ),
            );
          }}
        />
      ) : null}
      {full ? (
        <Text variant="muted">Quitá una cuenta para agregar otra.</Text>
      ) : null}
      <SecondaryButton
        title="Agregar cuenta"
        disabled={full || Boolean(pending) || removing}
        onPress={onAdd}
      />
    </FormModal>
  );
}

const styles = StyleSheet.create({
  title: {paddingRight: minTouchTarget},
  scroll: {flexShrink: 1, marginTop: spacing.md},
  list: {gap: spacing.xs},
  row: {flexDirection: 'row', alignItems: 'center', gap: spacing.sm},
  account: {
    flex: 1,
    minWidth: 0,
    minHeight: minTouchTarget,
    padding: spacing.sm,
    borderRadius: radii.md,
  },
  active: {backgroundColor: colors.input},
  pressed: {opacity: 0.7},
  confirm: {gap: spacing.xs, marginVertical: spacing.sm},
  actions: {flexDirection: 'row', flexWrap: 'wrap', gap: spacing.xs},
  error: {color: colors.danger, marginVertical: spacing.xs},
});
