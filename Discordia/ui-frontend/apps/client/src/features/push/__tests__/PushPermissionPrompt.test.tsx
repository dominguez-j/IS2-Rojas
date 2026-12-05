import {fireEvent, render, screen} from '@testing-library/react-native';

import type {PushRegistrationState} from '../viewmodel/usePushRegistration';
import {PushPermissionPrompt} from '../view/PushPermissionPrompt';

function registration(
  status: PushRegistrationState['status'],
): PushRegistrationState {
  return {
    status,
    enable: jest.fn().mockResolvedValue(undefined),
    dismiss: jest.fn(),
  };
}

describe('PushPermissionPrompt', () => {
  it('ofrece activar las notificaciones y permite posponerlo', async () => {
    const state = registration('prompt');
    await render(<PushPermissionPrompt registration={state} />);

    await fireEvent.press(screen.getByRole('button', {name: 'Activar'}));
    await fireEvent.press(screen.getByRole('button', {name: 'Ahora no'}));

    expect(state.enable).toHaveBeenCalledTimes(1);
    expect(state.dismiss).toHaveBeenCalledTimes(1);
  });

  it('explica el error de registro', async () => {
    await render(<PushPermissionPrompt registration={registration('error')} />);

    expect(
      screen.getByText(
        /No pudimos activar las notificaciones en este navegador/,
      ),
    ).toBeOnTheScreen();
  });

  it.each([
    'unsupported',
    'registering',
    'enabled',
    'denied',
    'dismissed',
  ] as const)('no se muestra en estado %s', async status => {
    await render(<PushPermissionPrompt registration={registration(status)} />);
    expect(screen.queryByText('Activar notificaciones')).toBeNull();
  });
});
