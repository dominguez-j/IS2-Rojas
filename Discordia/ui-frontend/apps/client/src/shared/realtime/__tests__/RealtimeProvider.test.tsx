import type {RealtimeCommandContext} from '../model/RealtimeCommand';
import {StrictMode, useEffect} from 'react';
import {act, render, waitFor} from '@testing-library/react-native';

import {
  RealtimeProvider,
  useMessagingSocket,
  useRealtimeSession,
} from '../RealtimeProvider';
import {ReactiveMessagingSocket} from '../data/ReactiveMessagingSocket';
import {FrameHandlerRegistry} from '../application/FrameHandlerRegistry';
import {RealtimeCommandFactory} from '../application/RealtimeCommandFactory';
import {RealtimeCommandExecutor} from '../application/RealtimeCommandExecutor';
import {RealtimeCommandPipeline} from '../application/RealtimeCommandPipeline';
import {systemRealtimeScheduler} from '../data/systemRealtimeScheduler';
import type {RealtimeEventSource} from '../model/RealtimeEventSource';
import type {WebSocketLike} from '../../../features/server/data/MessagingSocket';

function setup() {
  const wires: (WebSocketLike & {close: jest.Mock})[] = [];
  const runtimes: ReactiveMessagingSocket[] = [];
  const createRuntime = jest.fn(() => {
    const runtime = new ReactiveMessagingSocket({
      baseUrl: 'https://gateway.example',
      getAccessToken: () => 'token',
      refreshSession: async () => undefined,
      createSocket: () => {
        const wire = {
          send: jest.fn(),
          close: jest.fn(),
          onopen: null,
          onmessage: null,
          onclose: null,
          onerror: null,
        } as WebSocketLike & {close: jest.Mock};
        wires.push(wire);
        return wire;
      },
    });
    runtimes.push(runtime);
    return runtime;
  });
  return {wires, runtimes, createRuntime};
}

function Consumer({
  name,
  onClient,
  onFrame,
}: {
  name: string;
  onClient: jest.Mock;
  onFrame?: jest.Mock;
}) {
  const socket = useMessagingSocket();
  const {source} = useRealtimeSession();
  useEffect(() => {
    onClient(name, socket);
  }, [name, socket, onClient]);
  useEffect(() => {
    const subscription = source.frames$.subscribe(frame =>
      onFrame?.(name, frame),
    );
    return () => subscription.unsubscribe();
  }, [source, name, onFrame]);
  return null;
}

it('Home y ajustes comparten transporte y desmontar una vista no lo cierra', async () => {
  const {createRuntime, wires} = setup();
  const client = jest.fn(),
    frame = jest.fn();
  const tree = (settings: boolean) => (
    <RealtimeProvider createRuntime={createRuntime}>
      <Consumer name="home" onClient={client} onFrame={frame} />
      {settings && (
        <Consumer name="settings" onClient={client} onFrame={frame} />
      )}
    </RealtimeProvider>
  );
  const screen = await render(tree(true));
  expect(wires).toHaveLength(1);
  expect(client.mock.calls[0][1]).toBe(client.mock.calls[1][1]);
  await screen.rerender(tree(false));
  expect(wires[0]!.close).not.toHaveBeenCalled();
  await act(async () => {
    wires[0]!.onmessage?.({data: JSON.stringify({type: 'future-notice'})});
  });
  expect(frame).toHaveBeenCalledTimes(1);
  expect(frame).toHaveBeenCalledWith('home', {type: 'future-notice'});
  await screen.unmount();
  expect(wires[0]!.close).toHaveBeenCalledTimes(1);
});

it('StrictMode deja un solo transporte activo y recrea el runtime tras cleanup', async () => {
  const {createRuntime, wires} = setup();
  const client = jest.fn();
  const screen = await render(
    <StrictMode>
      <RealtimeProvider createRuntime={createRuntime}>
        <Consumer name="home" onClient={client} />
      </RealtimeProvider>
    </StrictMode>,
  );
  await waitFor(() => expect(client).toHaveBeenCalled());
  expect(createRuntime).toHaveBeenCalledTimes(2);
  expect(wires.filter(wire => wire.close.mock.calls.length === 0)).toHaveLength(
    1,
  );
  await screen.unmount();
  expect(wires.every(wire => wire.close.mock.calls.length === 1)).toBe(true);
});

it('el cambio de sesión dispone el runtime anterior y excluye sus callbacks', async () => {
  const a = setup(),
    b = setup();
  const client = jest.fn(),
    frame = jest.fn();
  const screen = await render(
    <RealtimeProvider key="a" createRuntime={a.createRuntime}>
      <Consumer name="home" onClient={client} onFrame={frame} />
    </RealtimeProvider>,
  );
  await screen.rerender(
    <RealtimeProvider key="b" createRuntime={b.createRuntime}>
      <Consumer name="home" onClient={client} onFrame={frame} />
    </RealtimeProvider>,
  );
  expect(a.wires[0]!.close).toHaveBeenCalledTimes(1);
  expect(b.wires).toHaveLength(1);
  await act(async () => {
    a.wires[0]!.onmessage?.({data: JSON.stringify({type: 'old'})});
  });
  expect(frame).not.toHaveBeenCalled();
  expect(client.mock.calls[0][1]).not.toBe(client.mock.calls.at(-1)[1]);
  await screen.unmount();
});

it('una nueva factory no entrega a los hijos un transporte ya dispuesto', async () => {
  const a = setup(),
    b = setup();
  const client = jest.fn();
  const screen = await render(
    <RealtimeProvider createRuntime={a.createRuntime}>
      <Consumer name="home" onClient={client} />
    </RealtimeProvider>,
  );
  await screen.rerender(
    <RealtimeProvider createRuntime={b.createRuntime}>
      <Consumer name="home" onClient={client} />
    </RealtimeProvider>,
  );
  expect(a.wires[0]!.close).toHaveBeenCalledTimes(1);
  expect(client.mock.calls.at(-1)[1]).toBe(b.runtimes[0]!.messagingSocket);
  await screen.unmount();
});

it('comparte la conexión con el pipeline y cancela sus efectos al salir de sesión', async () => {
  const {createRuntime, wires} = setup();
  const write = jest.fn();
  let finish!: () => void;
  const gate = new Promise<void>(resolve => {
    finish = resolve;
  });
  const createPipeline = jest.fn((source: RealtimeEventSource) => {
    type TestContext = RealtimeCommandContext & {write: () => void};
    const registry = new FrameHandlerRegistry<TestContext>([
      {
        origin: 'socket',
        type: 'test.slow',
        handler: {
          createCommand: () => ({
            key: 'test:slow',
            scheduling: 'fifo',
            execute: async context => {
              await gate;
              context.session.commit(context.write);
              return {status: 'success'};
            },
          }),
        },
      },
    ]);
    const executor = new RealtimeCommandExecutor(
      systemRealtimeScheduler,
      session => ({session, clock: systemRealtimeScheduler, write}),
    );
    return new RealtimeCommandPipeline(
      source,
      new RealtimeCommandFactory(registry),
      executor,
    );
  });
  const screen = await render(
    <RealtimeProvider
      createRuntime={createRuntime}
      createPipeline={createPipeline}>
      <Consumer name="home" onClient={jest.fn()} />
    </RealtimeProvider>,
  );
  expect(wires).toHaveLength(1);
  expect(createPipeline).toHaveBeenCalledTimes(1);
  await act(async () => {
    wires[0]!.onmessage?.({data: JSON.stringify({type: 'test.slow'})});
  });
  await screen.unmount();
  await act(async () => {
    finish();
    await gate;
  });
  expect(write).not.toHaveBeenCalled();
  expect(wires[0]!.close).toHaveBeenCalledTimes(1);
});
