import {
  createContext,
  type PropsWithChildren,
  useContext,
  useState,
} from 'react';
import {StyleSheet, View} from 'react-native';

import {
  FormModal,
  SecondaryButton,
  Text,
  colors,
  spacing,
} from '@discordia/design-system';

import type {PushMuteRepository, PushMuteTarget} from '../model/PushMute';
import {usePushMute} from '../viewmodel/usePushMute';

const PushMuteContext = createContext<
  ((target: PushMuteTarget) => void) | null
>(null);

const durations = [
  {label: '5 minutos', value: '0d0h5m'},
  {label: '1 hora', value: '0d1h0m'},
  {label: '1 día', value: '1d0h0m'},
  {label: '7 días', value: '7d0h0m'},
  {label: 'Indefinidamente', value: ''},
];

export function useOpenPushMute() {
  return useContext(PushMuteContext);
}

export function PushMuteProvider({
  repository,
  children,
}: PropsWithChildren<{repository: PushMuteRepository | null}>) {
  const [target, setTarget] = useState<PushMuteTarget | null>(null);

  return (
    <PushMuteContext.Provider value={repository ? setTarget : null}>
      {children}
      {repository && target ? (
        <PushMuteModal
          key={`${target.scope}:${target.id}`}
          repository={repository}
          target={target}
          onClose={() => setTarget(null)}
        />
      ) : null}
    </PushMuteContext.Provider>
  );
}

function PushMuteModal({
  repository,
  target,
  onClose,
}: {
  repository: PushMuteRepository;
  target: PushMuteTarget;
  onClose: () => void;
}) {
  const {status, error, saving, update, retry} = usePushMute(
    repository,
    target,
  );
  const muted = status?.muted;
  const mutedUntil = status?.mutedUntil;

  return (
    <FormModal
      closeLabel="Cerrar notificaciones"
      onClose={saving ? undefined : onClose}>
      <View style={styles.content}>
        <Text variant="title">Notificaciones de {target.label}</Text>
        {error ? (
          <Text accessibilityRole="alert" variant="body" style={styles.error}>
            {error}
          </Text>
        ) : null}
        {!status && !error ? (
          <Text variant="muted">Consultando preferencias…</Text>
        ) : null}
        {!status && error ? (
          <SecondaryButton title="Reintentar" onPress={retry} />
        ) : null}
        {status && muted ? (
          <>
            <Text variant="muted">
              {mutedUntil
                ? `Notificaciones push silenciadas hasta ${new Date(mutedUntil).toLocaleString()}.`
                : 'Notificaciones push silenciadas indefinidamente.'}
            </Text>
            <SecondaryButton
              title="Reactivar notificaciones"
              disabled={saving}
              onPress={() => void update(null)}
            />
          </>
        ) : null}
        {status && !muted ? (
          <>
            <Text variant="muted">
              Silenciar las notificaciones push durante
            </Text>
            <View style={styles.durations}>
              {durations.map(({label, value}) => (
                <SecondaryButton
                  key={label}
                  title={label}
                  compact
                  disabled={saving}
                  onPress={() => void update(value)}
                />
              ))}
            </View>
          </>
        ) : null}
      </View>
    </FormModal>
  );
}

const styles = StyleSheet.create({
  content: {width: '100%', gap: spacing.md},
  durations: {flexDirection: 'row', flexWrap: 'wrap', gap: spacing.sm},
  error: {color: colors.danger},
});
