import {act, render, screen} from '@testing-library/react-native';
import {Text} from 'react-native';

import {RealtimeProvider, usePresenceStatuses} from '../RealtimeProvider';
import {ReactiveMessagingSocket} from '../data/ReactiveMessagingSocket';
import type {WebSocketLike} from '../../../features/server/data/MessagingSocket';

function Status({username}: {username: string}) {
  const presence = usePresenceStatuses([username]);
  return <Text testID="status">{presence.get(username) ?? 'sin datos'}</Text>;
}

describe('usePresenceStatuses', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => jest.useRealTimers());

  it('sin sesión realtime no hay datos', async () => {
    await render(<Status username="ana" />);
    expect(screen.getByTestId('status')).toHaveTextContent('sin datos');
  });

  it('consulta al usuario por el socket y se actualiza con el aviso', async () => {
    let wire!: WebSocketLike & {send: jest.Mock};
    const createRuntime = () =>
      new ReactiveMessagingSocket({
        baseUrl: 'https://gateway.example',
        getAccessToken: () => 'token',
        refreshSession: async () => undefined,
        createNonce: () => 'request-1',
        createSocket: () => {
          wire = {
            send: jest.fn(),
            close: jest.fn(),
            onopen: null,
            onmessage: null,
            onclose: null,
            onerror: null,
          } as WebSocketLike & {send: jest.Mock};
          return wire;
        },
      });
    await render(
      <RealtimeProvider createRuntime={createRuntime}>
        <Status username="ana" />
      </RealtimeProvider>,
    );
    const emit = (frame: object) =>
      act(async () => {
        wire.onmessage?.({data: JSON.stringify(frame)});
      });

    await emit({type: 'ready', username: 'lucia'});
    await act(async () => {
      jest.advanceTimersByTime(100);
    });
    const query = wire.send.mock.calls
      .map(([data]) => JSON.parse(data as string))
      .find(frame => frame.type === 'presence.query');
    expect(query).toEqual({
      type: 'presence.query',
      requestId: 'request-1',
      usernames: ['ana'],
    });

    await emit({
      type: 'presence.statuses',
      requestId: 'request-1',
      statuses: {ana: 'online'},
    });
    expect(screen.getByTestId('status')).toHaveTextContent('online');
  });
});
