import {BehaviorSubject, Subject} from 'rxjs';
import {z} from 'zod';

import {FrameHandlerRegistry} from '../application/FrameHandlerRegistry';
import {RealtimeCommandFactory} from '../application/RealtimeCommandFactory';
import {RealtimeCommandExecutor} from '../application/RealtimeCommandExecutor';
import {RealtimeCommandPipeline} from '../application/RealtimeCommandPipeline';
import {ReactiveMessagingSocket} from '../data/ReactiveMessagingSocket';
import {systemRealtimeScheduler} from '../data/systemRealtimeScheduler';
import type {
  FrameCommandHandler,
  RealtimeCommandResult,
} from '../model/RealtimeCommand';
import type {
  RealtimeConnectionState,
  RealtimeFrame,
} from '../model/RealtimeEventSource';
import {
  thumbnailRefreshRegistration,
  type ThumbnailRefreshContext,
} from '../../../features/profile/model/ThumbnailRefreshCommand';
import type {WebSocketLike} from '../../../features/server/data/MessagingSocket';
import {Store} from '../../repository/store';

function fakeSource() {
  const frames = new Subject<RealtimeFrame>();
  return {
    frames,
    source: {
      frames$: frames.asObservable(),
      connectionState$: new BehaviorSubject<RealtimeConnectionState>({
        status: 'idle',
        generation: 0,
      }),
      start: jest.fn(),
      dispose: () => frames.complete(),
    },
  };
}
const schema = z.object({
  type: z.literal('test.store-write'),
  value: z.number().int(),
});
beforeEach(() => {
  jest.useFakeTimers();
  jest.setSystemTime(0);
});
afterEach(() => {
  jest.clearAllTimers();
  jest.useRealTimers();
});

it('recorre wrapper, factory y ejecutor hasta el Store existente sin ningún efecto de TN', async () => {
  const wire: WebSocketLike = {
    send: jest.fn(),
    close: jest.fn(),
    onopen: null,
    onmessage: null,
    onclose: null,
    onerror: null,
  };
  const source = new ReactiveMessagingSocket({
    baseUrl: 'https://gateway.example',
    getAccessToken: () => 'token',
    refreshSession: async () => undefined,
    createSocket: () => wire,
  });
  const store = new Store<number, unknown>(0);
  const handler: FrameCommandHandler = {
    createCommand: input => {
      const parsed = schema.safeParse(input);
      if (!parsed.success) return null;
      return {
        key: 'test:counter',
        scheduling: 'coalesce',
        execute: async context => {
          context.session.commit(() => store.pushValue(parsed.data.value));
          return {status: 'success'};
        },
      };
    },
  };
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {origin: 'socket', type: 'test.store-write', handler},
    ]),
  );
  const executor = new RealtimeCommandExecutor(
    systemRealtimeScheduler,
    session => ({session, clock: systemRealtimeScheduler}),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  const results: RealtimeCommandResult[] = [];
  pipeline.results$.subscribe(value => results.push(value));
  pipeline.start();
  pipeline.start();
  const emit = (payload: unknown) =>
    wire.onmessage?.({data: JSON.stringify(payload)});
  emit({type: 'ready', username: 'mateo'});
  emit(null);
  emit({type: 'unknown'});
  emit({type: 'test.store-write', value: 'invalid'});
  emit({type: 'thumbnail-refresh', username: 'mateo'});
  await jest.advanceTimersByTimeAsync(300);
  expect(results).toEqual([]);
  expect(store.value.value).toBe(0);
  emit({type: 'test.store-write', value: 1});
  emit({type: 'test.store-write', value: 2});
  await jest.advanceTimersByTimeAsync(250);
  expect(store.value.value).toBe(2);
  expect(results).toEqual([{key: 'test:counter', status: 'success'}]);
  pipeline.dispose();
  source.dispose();
});

it('un frame no puede despachar un handler reservado a eventos internos', async () => {
  const {source, frames} = fakeSource();
  const execute = jest.fn(async () => ({status: 'success' as const}));
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {
        origin: 'timer',
        type: 'test.internal',
        handler: {
          createCommand: () => ({
            key: 'test:internal',
            scheduling: 'fifo',
            execute,
          }),
        },
      },
    ]),
  );
  const executor = new RealtimeCommandExecutor(
    systemRealtimeScheduler,
    session => ({session, clock: systemRealtimeScheduler}),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  expect(
    pipeline.dispatch({origin: 'timer', payload: {type: 'test.internal'}}),
  ).toBe(false);
  pipeline.start();
  frames.next({origin: 'timer', type: 'test.internal'});
  expect(execute).not.toHaveBeenCalled();
  expect(
    pipeline.dispatch({origin: 'timer', payload: {type: 'test.internal'}}),
  ).toBe(true);
  await Promise.resolve();
  expect(execute).toHaveBeenCalledTimes(1);
  pipeline.dispose();
  expect(
    pipeline.dispatch({origin: 'timer', payload: {type: 'test.internal'}}),
  ).toBe(false);
});

it('al cerrar la fuente cancela trabajo y no publica un resultado o commit tardío', async () => {
  const {source, frames} = fakeSource();
  let finish!: () => void;
  const write = jest.fn();
  const gate = new Promise<void>(resolve => {
    finish = resolve;
  });
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {
        origin: 'socket',
        type: 'test.slow',
        handler: {
          createCommand: () => ({
            key: 'test:slow',
            scheduling: 'fifo',
            execute: async context => {
              await gate;
              context.session.commit(write);
              return {status: 'success'};
            },
          }),
        },
      },
    ]),
  );
  const executor = new RealtimeCommandExecutor(
    systemRealtimeScheduler,
    session => ({session, clock: systemRealtimeScheduler}),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  const results: RealtimeCommandResult[] = [];
  pipeline.results$.subscribe(value => results.push(value));
  pipeline.start();
  frames.next({type: 'test.slow'});
  source.dispose();
  finish();
  await Promise.resolve();
  await Promise.resolve();
  expect(write).not.toHaveBeenCalled();
  expect(results).toEqual([{key: 'test:slow', status: 'cancelled'}]);
  pipeline.dispose();
});

it('un registro vacío omite todos los frames sin ejecutar comandos', async () => {
  const {source, frames} = fakeSource();
  const executor = new RealtimeCommandExecutor(
    systemRealtimeScheduler,
    session => ({session, clock: systemRealtimeScheduler}),
  );
  const enqueue = jest.spyOn(executor, 'enqueue');
  const pipeline = new RealtimeCommandPipeline(
    source,
    new RealtimeCommandFactory(new FrameHandlerRegistry()),
    executor,
  );
  pipeline.start();
  for (const type of [
    'ready',
    'message.created',
    'ack',
    'error',
    'thumbnail-refresh',
    'channel-refresh',
  ])
    frames.next({type});
  await jest.advanceTimersByTimeAsync(1000);
  expect(enqueue).not.toHaveBeenCalled();
  pipeline.dispose();
  source.dispose();
});

it('valida el aviso de TN y agrupa por usuario antes de invocar el puerto', async () => {
  const {source, frames} = fakeSource();
  const refreshThumbnail = jest.fn(async () => ({status: 'success' as const}));
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([thumbnailRefreshRegistration('mateo')]),
  );
  const executor = new RealtimeCommandExecutor<ThumbnailRefreshContext>(
    systemRealtimeScheduler,
    session => ({
      session,
      clock: systemRealtimeScheduler,
      thumbnails: {refreshThumbnail},
    }),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  pipeline.start();

  const type = 'thumbnail-refresh';
  const uploadId = '9c7a6b5d-4936-4a28-9e39-0519a6d2b42a';
  frames.next({type, username: 'Mateo'});
  frames.next({type, username: 'ignorado', uploadId: 'invalid'});
  frames.next({type, username: 'omitido'});
  frames.next({
    type,
    username: 'mateo',
    uploadId: 'ce030bdc-1699-4056-927f-2ea74d8e0cbb',
  });
  frames.next({type, username: 'mateo', uploadId, crop: {width: 100}});
  frames.next({type, username: 'lucia', uploadId});
  expect(refreshThumbnail).not.toHaveBeenCalled();

  await jest.advanceTimersByTimeAsync(250);
  expect(refreshThumbnail).toHaveBeenCalledTimes(1);
  expect(refreshThumbnail).toHaveBeenCalledWith(
    {username: 'mateo', uploadId},
    expect.objectContaining({
      signal: expect.any(AbortSignal),
      commit: expect.any(Function),
    }),
  );
  frames.next({type, username: 'mateo'});
  await jest.advanceTimersByTimeAsync(250);
  expect(refreshThumbnail).toHaveBeenLastCalledWith(
    {username: 'mateo'},
    expect.anything(),
  );
  pipeline.dispose();
});

it('cancela un aviso valido de TN mientras el puerto de datos no esta conectado', async () => {
  const {source, frames} = fakeSource();
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([thumbnailRefreshRegistration('mateo')]),
  );
  const executor = new RealtimeCommandExecutor<ThumbnailRefreshContext>(
    systemRealtimeScheduler,
    session => ({session, clock: systemRealtimeScheduler}),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  const results: RealtimeCommandResult[] = [];
  pipeline.results$.subscribe(result => results.push(result));
  pipeline.start();

  frames.next({
    type: 'thumbnail-refresh',
    username: 'mateo',
    uploadId: '9c7a6b5d-4936-4a28-9e39-0519a6d2b42a',
  });
  await jest.advanceTimersByTimeAsync(250);

  expect(results).toEqual([{key: 'thumbnail:mateo', status: 'cancelled'}]);
  pipeline.dispose();
});
