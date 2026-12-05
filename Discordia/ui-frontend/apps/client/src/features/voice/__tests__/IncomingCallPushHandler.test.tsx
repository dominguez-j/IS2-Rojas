import {render} from '@testing-library/react-native';

import type {IncomingCallPush} from '../model/IncomingCallPush';
import {IncomingCallPushHandler} from '../view/IncomingCallPushHandler';
import {IncomingCallPushContext} from '../viewmodel/incomingCallPushContext';
import {PrivateCallsContext} from '../viewmodel/usePrivateCalls';
import {fakePrivateCallsState} from './fakes';

const mockShowToast = jest.fn();

jest.mock('@discordia/config', () => ({
  ...jest.requireActual('@discordia/config'),
  getEnvironment: () => 'production',
}));
jest.mock('@discordia/design-system', () => ({
  useToast: () => ({showToast: mockShowToast}),
}));

test('espera la sesión y pide la cuenta destinataria antes de rechazar', async () => {
  const pending: IncomingCallPush = {
    callId: '2908c4e9-9c1e-4fc2-a5e1-9c943db04957',
    action: 'reject',
    environment: 'production',
    recipient: 'nico',
    expiresAt: Date.now() + 30_000,
  };
  const clear = jest.fn();
  const openFromPush = jest.fn(async () => 'opened' as const);
  const context = fakePrivateCallsState({openFromPush});
  const view = (username: string | null) => (
    <IncomingCallPushContext.Provider value={{pending, clear}}>
      <PrivateCallsContext.Provider value={context}>
        <IncomingCallPushHandler username={username} />
      </PrivateCallsContext.Provider>
    </IncomingCallPushContext.Provider>
  );

  const screen = await render(view(null));
  expect(openFromPush).not.toHaveBeenCalled();
  expect(mockShowToast).not.toHaveBeenCalled();

  await screen.rerender(view('ana'));
  expect(openFromPush).not.toHaveBeenCalled();
  expect(clear).not.toHaveBeenCalled();
  expect(mockShowToast).toHaveBeenCalledWith({
    message: 'Cambiá a la cuenta nico para abrir la llamada.',
  });

  await screen.rerender(view('nico'));
  expect(openFromPush).toHaveBeenCalledWith(
    pending,
    false,
    expect.any(Function),
  );
  expect(clear).toHaveBeenCalledWith(pending);
});
