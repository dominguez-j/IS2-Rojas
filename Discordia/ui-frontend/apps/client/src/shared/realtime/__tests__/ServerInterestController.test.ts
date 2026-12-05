import {ServerInterestController} from '../application/ServerInterestController';
import {ReactiveMessagingSocket} from '../data/ReactiveMessagingSocket';
import type {WebSocketLike} from '../../../features/server/data/MessagingSocket';

const A = '29b08615-b762-441d-8dca-980bb650ca7b';
const B = '8f2c9e31-8cb4-4996-a9c7-15e997b267a8';

function setup() {
  const wires: (WebSocketLike & {send: jest.Mock})[] = [];
  let request = 0;
  const source = new ReactiveMessagingSocket({
    baseUrl: 'https://gateway.example',
    getAccessToken: () => 'token',
    refreshSession: async () => undefined,
    createNonce: () => `request-${++request}`,
    reconnectDelayMs: () => 5,
    createSocket: () => {
      const wire = {
        send: jest.fn(),
        close: jest.fn(),
        onopen: null,
        onmessage: null,
        onclose: null,
        onerror: null,
      };
      wires.push(wire);
      return wire;
    },
  });
  const interest = new ServerInterestController(source, source.messagingSocket);
  const emit = (frame: object, wire = wires.at(-1)!) =>
    wire.onmessage?.({data: JSON.stringify(frame)});
  const sent = () =>
    wires.at(-1)!.send.mock.calls.map(([data]) => JSON.parse(data));
  return {
    interest,
    wires,
    emit,
    sent,
    dispose: () => {
      interest.dispose();
      source.dispose();
    },
  };
}

beforeEach(() => jest.useFakeTimers());
afterEach(() => jest.useRealTimers());

it('envia la ultima seleccion al quedar listo y retira el interes al salir del servidor', () => {
  const {interest, emit, sent, dispose} = setup();
  interest.select(A);
  interest.select(B);
  expect(sent()).toEqual([]);
  emit({type: 'ready'});
  expect(sent()).toEqual([
    {type: 'server.watch.set', serverId: B, requestId: 'request-1'},
  ]);
  emit({type: 'server.watch.set.ack', serverId: B, requestId: 'request-1'});
  interest.select(null);
  expect(sent().at(-1)).toEqual({
    type: 'server.watch.set',
    serverId: null,
    requestId: 'request-2',
  });
  dispose();
});

it('ignora errores tardios y confirma solo la solicitud y el destino vigentes', () => {
  const {interest, emit, sent, dispose} = setup();
  const oldFailure = jest.fn();
  const newFailure = jest.fn();
  emit({type: 'ready'});
  interest.select(A, oldFailure);
  interest.select(B, newFailure);
  emit({type: 'error', requestId: 'request-1'});
  emit({type: 'server.watch.set.ack', serverId: A, requestId: 'request-2'});
  expect(oldFailure).not.toHaveBeenCalled();
  jest.advanceTimersByTime(10_000);
  expect(newFailure).toHaveBeenCalledTimes(1);
  interest.retry();
  expect(sent().at(-1)).toMatchObject({serverId: B, requestId: 'request-3'});
  emit({type: 'server.watch.set.ack', serverId: B, requestId: 'request-3'});
  interest.retry();
  expect(sent()).toHaveLength(3);
  dispose();
});

it('reconecta con el ultimo servidor y mantiene silencioso el fallo automatico', () => {
  const {interest, emit, sent, wires, dispose} = setup();
  const failure = jest.fn();
  emit({type: 'ready'});
  interest.select(A);
  interest.select(B, failure);
  const old = wires[0]!;
  old.onclose?.({code: 1006});
  jest.advanceTimersByTime(5);
  emit({type: 'ready'});
  expect(sent()).toEqual([
    {type: 'server.watch.set', serverId: B, requestId: 'request-3'},
  ]);
  emit({type: 'error', requestId: 'request-2'}, old);
  emit({type: 'error', requestId: 'request-3'});
  expect(failure).not.toHaveBeenCalled();
  dispose();
});
