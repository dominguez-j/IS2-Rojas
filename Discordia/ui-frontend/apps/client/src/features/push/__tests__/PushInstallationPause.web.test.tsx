import {ToastProvider} from '@discordia/design-system';
import {fireEvent, render, screen} from '@testing-library/react-native';

import {AccountPushSettingsContext} from '../view/AccountPushSettings';
import {PushInstallationPause} from '../view/PushInstallationPause.web';
import type {AccountPushSettings} from '../viewmodel/useAccountPushRegistration';

function settings(
  overrides: Partial<AccountPushSettings> = {},
): AccountPushSettings {
  return {
    registration: {status: 'enabled', enable: jest.fn(), dismiss: jest.fn()},
    simulated: false,
    busy: false,
    paused: false,
    setPaused: jest.fn().mockResolvedValue(undefined),
    ...overrides,
  };
}

const label = 'Notificaciones de esta cuenta en este navegador';

it('muestra el estado confirmado y cambia la pausa de la cuenta', async () => {
  const value = settings();
  await render(
    <AccountPushSettingsContext.Provider value={value}>
      <PushInstallationPause />
    </AccountPushSettingsContext.Provider>,
    {wrapper: ToastProvider},
  );

  const toggle = screen.getByRole('switch', {name: label, checked: true});
  await fireEvent.press(toggle);
  expect(value.setPaused).toHaveBeenCalledWith(true);
});

it.each([
  ['prompt', 'Activar notificaciones'],
  ['dismissed', 'Activar notificaciones'],
  ['error', 'Reintentar'],
  ['enabled', 'Reintentar'],
] as const)(
  'ofrece una acción para el estado %s sin registro confirmado',
  async (status, action) => {
    const enable = jest.fn();
    await render(
      <AccountPushSettingsContext.Provider
        value={settings({
          paused: undefined,
          registration: {status, enable, dismiss: jest.fn()},
        })}>
        <PushInstallationPause />
      </AccountPushSettingsContext.Provider>,
    );

    expect(screen.getByText(label)).toBeOnTheScreen();
    expect(screen.queryByRole('switch')).toBeNull();
    expect(enable).not.toHaveBeenCalled();
    await fireEvent.press(screen.getByRole('button', {name: action}));
    expect(enable).toHaveBeenCalledTimes(1);
  },
);

it.each(['registering', 'denied'] as const)(
  'explica el estado %s sin acciones',
  async status => {
    await render(
      <AccountPushSettingsContext.Provider
        value={settings({
          paused: undefined,
          registration: {status, enable: jest.fn(), dismiss: jest.fn()},
        })}>
        <PushInstallationPause />
      </AccountPushSettingsContext.Provider>,
    );
    expect(screen.getByText(label)).toBeOnTheScreen();
    expect(screen.queryByRole('button')).toBeNull();
  },
);

it('deshabilita el interruptor mientras NS confirma el cambio', async () => {
  const value = settings({busy: true});
  await render(
    <AccountPushSettingsContext.Provider value={value}>
      <PushInstallationPause />
    </AccountPushSettingsContext.Provider>,
    {wrapper: ToastProvider},
  );
  const toggle = screen.getByRole('switch', {name: label});
  expect(toggle).toBeDisabled();
  await fireEvent.press(toggle);
  expect(value.setPaused).not.toHaveBeenCalled();
});
