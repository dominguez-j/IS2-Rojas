import {ReactiveMessagingSocket} from '../data/ReactiveMessagingSocket';
import type {WebSocketLike} from '../../../features/server/data/MessagingSocket';

class Wire implements WebSocketLike {
  static instances: Wire[] = [];
  onopen: (() => void) | null = null;
  onmessage: ((event: {data: unknown}) => void) | null = null;
  onclose: ((event: {code: number}) => void) | null = null;
  onerror: ((event: unknown) => void) | null = null;
  closed = false;
  constructor(readonly url: string) {
    Wire.instances.push(this);
  }
  send(): void {
    /* No se ejercitan acciones de chat en esta fachada. */
  }
  close(): void {
    this.closed = true;
    this.onclose?.({code: 1000});
  }
  emit(frame: unknown): void {
    this.onmessage?.({data: JSON.stringify(frame)});
  }
}

function source(refreshSession: () => Promise<void> = async () => undefined) {
  Wire.instances = [];
  return new ReactiveMessagingSocket({
    baseUrl: 'https://gateway.example',
    getAccessToken: () => 'test-token',
    refreshSession,
    createSocket: url => new Wire(url),
    reconnectDelayMs: () => 0,
  });
}
const flush = () => new Promise(resolve => setTimeout(resolve, 0));

describe('ReactiveMessagingSocket', () => {
  it('comparte una conexión entre observadores sin replay de frames', () => {
    const socket = source();
    const a = jest.fn(),
      b = jest.fn();
    const one = socket.frames$.subscribe(a);
    const wire = Wire.instances[0]!;
    wire.emit({type: 'ready', username: 'mateo'});
    a.mockClear();
    wire.emit({type: 'future-notice', value: 1});
    const two = socket.frames$.subscribe(b);
    expect(b).not.toHaveBeenCalled();
    wire.emit({type: 'future-notice', value: 2});
    expect(a).toHaveBeenCalledTimes(2);
    expect(b).toHaveBeenCalledTimes(1);
    expect(Wire.instances).toHaveLength(1);
    one.unsubscribe();
    two.unsubscribe();
    socket.dispose();
  });

  it('no abre conexiones al construir ni al observar solo el estado', () => {
    const socket = source();
    const state = jest.fn();
    socket.connectionState$.subscribe(state);
    expect(Wire.instances).toHaveLength(0);
    expect(state).toHaveBeenLastCalledWith({status: 'idle', generation: 0});
    socket.start();
    socket.start();
    expect(Wire.instances).toHaveLength(1);
    expect(state).toHaveBeenLastCalledWith({
      status: 'connecting',
      generation: 1,
    });
    Wire.instances[0]!.onopen?.();
    expect(state).toHaveBeenLastCalledWith({
      status: 'connecting',
      generation: 1,
    });
    Wire.instances[0]!.emit({type: 'ready', username: 'mateo'});
    expect(state).toHaveBeenLastCalledWith({status: 'ready', generation: 1});
    socket.dispose();
  });

  it('descarta JSON inválido o no objeto sin romper el transporte heredado', () => {
    const socket = source();
    const received = jest.fn();
    socket.frames$.subscribe(received);
    const wire = Wire.instances[0]!;
    for (const data of ['{', 'null', '[]', 'true', '1', '\"text\"', '{}', 4]) {
      expect(() => wire.onmessage?.({data})).not.toThrow();
    }
    expect(received).not.toHaveBeenCalled();
    wire.emit({type: 'future-notice'});
    expect(received).toHaveBeenCalledWith({type: 'future-notice'});
    socket.dispose();
  });

  it('reconecta sin oyentes de chat e ignora callbacks del socket anterior', async () => {
    const socket = source();
    const received = jest.fn();
    const states: {status: string; generation: number}[] = [];
    socket.connectionState$.subscribe(value => states.push(value));
    socket.frames$.subscribe(received);
    const old = Wire.instances[0]!;
    old.emit({type: 'ready', username: 'mateo'});
    old.onclose?.({code: 1006});
    await flush();
    const current = Wire.instances[1]!;
    current.emit({type: 'ready', username: 'mateo'});
    received.mockClear();
    old.emit({type: 'ack', nonce: 'stale'});
    old.onclose?.({code: 4401});
    current.emit({type: 'future-notice'});
    expect(received).toHaveBeenCalledTimes(1);
    expect(received).toHaveBeenLastCalledWith({type: 'future-notice'});
    expect(states).toEqual([
      {status: 'idle', generation: 0},
      {status: 'connecting', generation: 1},
      {status: 'ready', generation: 1},
      {status: 'disconnected', generation: 1},
      {status: 'connecting', generation: 2},
      {status: 'ready', generation: 2},
    ]);
    socket.dispose();
  });

  it('la baja de un observador no desconecta a los demás', () => {
    const socket = source();
    const received = jest.fn();
    const one = socket.frames$.subscribe(jest.fn());
    socket.frames$.subscribe(received);
    one.unsubscribe();
    Wire.instances[0]!.emit({type: 'future-notice'});
    expect(received).toHaveBeenCalledTimes(1);
    expect(Wire.instances[0]!.closed).toBe(false);
    socket.dispose();
  });

  it('dispose completa streams, cierra el transporte y cancela reconexiones', async () => {
    const socket = source();
    const received = jest.fn();
    const completed = jest.fn();
    socket.frames$.subscribe({next: received, complete: completed});
    const states = jest.fn();
    socket.connectionState$.subscribe(states);
    const wire = Wire.instances[0]!;
    wire.onclose?.({code: 1006});
    socket.dispose();
    socket.dispose();
    socket.start();
    wire.emit({type: 'late'});
    await flush();
    expect(Wire.instances).toHaveLength(1);
    expect(received).not.toHaveBeenCalled();
    expect(completed).toHaveBeenCalledTimes(1);
    expect(states).toHaveBeenLastCalledWith({status: 'closed', generation: 2});
    const late = jest.fn();
    socket.frames$.subscribe({complete: late});
    expect(late).toHaveBeenCalledTimes(1);
  });

  it('no reabre un runtime dispuesto cuando termina el refresh de sesión', async () => {
    let finish!: () => void;
    const refresh = jest.fn(
      () =>
        new Promise<void>(resolve => {
          finish = resolve;
        }),
    );
    const socket = source(refresh);
    socket.start();
    Wire.instances[0]!.onclose?.({code: 4401});
    expect(refresh).toHaveBeenCalledTimes(1);
    socket.dispose();
    finish();
    await flush();
    expect(Wire.instances).toHaveLength(1);
  });

  it('delega el token renovado al transporte al reconectar', async () => {
    Wire.instances = [];
    let token = 'old';
    const socket = new ReactiveMessagingSocket({
      baseUrl: 'https://gateway.example',
      getAccessToken: () => token,
      refreshSession: async () => {
        token = 'new';
      },
      createSocket: url => new Wire(url),
      reconnectDelayMs: () => 0,
    });
    socket.start();
    Wire.instances[0]!.onclose?.({code: 4401});
    await flush();
    expect(Wire.instances[1]!.url).toContain('access_token=new');
    socket.dispose();
  });

  it('un runtime nuevo después de dispose permite remount sin compartir generaciones', () => {
    const first = source();
    first.start();
    const old = Wire.instances[0]!;
    first.dispose();
    const next = new ReactiveMessagingSocket({
      baseUrl: 'https://gateway.example',
      getAccessToken: () => 'test-token',
      refreshSession: async () => undefined,
      createSocket: url => new Wire(url),
    });
    const received = jest.fn();
    next.frames$.subscribe(received);
    old.emit({type: 'late'});
    old.onclose?.({code: 1006});
    Wire.instances[1]!.emit({type: 'current'});
    expect(received).toHaveBeenCalledTimes(1);
    expect(old.closed).toBe(true);
    next.dispose();
  });

  it('cierra la conexión si un observador dispone el runtime al comenzar a conectar', () => {
    const socket = source();
    socket.connectionState$.subscribe(state => {
      if (state.status === 'connecting') socket.dispose();
    });
    socket.start();
    expect(Wire.instances).toHaveLength(1);
    expect(Wire.instances[0]!.closed).toBe(true);
    socket.start();
    expect(Wire.instances).toHaveLength(1);
  });

  it('dos frames iguales en la conexión vigente siguen siendo dos entregas', () => {
    const socket = source();
    const received = jest.fn();
    socket.frames$.subscribe(received);
    const frame = {type: 'thumbnail-refresh', username: 'mateo'};
    Wire.instances[0]!.emit(frame);
    Wire.instances[0]!.emit(frame);
    expect(received).toHaveBeenCalledTimes(2);
    socket.dispose();
  });
});
