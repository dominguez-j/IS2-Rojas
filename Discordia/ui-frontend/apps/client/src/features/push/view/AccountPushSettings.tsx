import {createContext, useContext} from 'react';
import {View} from 'react-native';
import {
  SecondaryButton,
  spacing,
  Switch,
  Text,
  useToast,
} from '@discordia/design-system';
import type {AccountPushSettings} from '../viewmodel/useAccountPushRegistration';

type PushSettings = Omit<AccountPushSettings, 'setPaused'> &
  Partial<Pick<AccountPushSettings, 'setPaused'>>;

export const AccountPushSettingsContext = createContext<PushSettings | null>(
  null,
);

export function AccountPushPause({browser = false}: {browser?: boolean}) {
  const settings = useContext(AccountPushSettingsContext);
  if (!settings) return null;
  const label = browser
    ? 'Notificaciones de esta cuenta en este navegador'
    : 'Notificaciones de esta cuenta en este dispositivo';

  if (settings.paused !== undefined && settings.setPaused)
    return (
      <PauseControl
        settings={{...settings, setPaused: settings.setPaused}}
        paused={settings.paused}
        label={label}
      />
    );
  if (settings.registration.status === 'unsupported') return null;

  const {status, enable} = settings.registration;
  const message =
    status === 'registering'
      ? 'Consultando el estado de las notificaciones.'
      : status === 'denied'
        ? browser
          ? 'Permití las notificaciones en la configuración del sitio para activarlas.'
          : 'Permití las notificaciones de Discordia desde los ajustes de Android.'
        : status === 'prompt' || status === 'dismissed'
          ? 'Activá las notificaciones para poder pausarlas desde tu perfil.'
          : browser
            ? 'No pudimos confirmar las notificaciones de este navegador.'
            : 'No pudimos confirmar el registro de notificaciones.';
  const action =
    status === 'prompt' || status === 'dismissed'
      ? 'Activar notificaciones'
      : 'Reintentar';
  return (
    <View style={{marginTop: spacing.md, gap: spacing.sm}}>
      <Text>{label}</Text>
      <Text variant="hint" accessibilityLiveRegion="polite">
        {message}
      </Text>
      {status !== 'denied' && status !== 'registering' ? (
        <SecondaryButton
          title={action}
          disabled={settings.busy}
          onPress={() => void enable()}
        />
      ) : null}
    </View>
  );
}

function PauseControl({
  settings,
  paused,
  label,
}: {
  settings: AccountPushSettings;
  paused: boolean;
  label: string;
}) {
  const {showToast} = useToast();
  return (
    <View style={{marginTop: spacing.md, gap: spacing.sm}}>
      <Text>{label}</Text>
      {settings.simulated ? (
        <Text variant="hint">Simulación de push</Text>
      ) : null}
      <Switch
        accessibilityLabel={label}
        value={!paused}
        disabled={settings.busy}
        onValueChange={enabled => {
          void settings.setPaused(!enabled).catch(() =>
            showToast({
              message:
                'No se pudo confirmar el cambio de notificaciones. Intentá de nuevo.',
            }),
          );
        }}
      />
    </View>
  );
}
