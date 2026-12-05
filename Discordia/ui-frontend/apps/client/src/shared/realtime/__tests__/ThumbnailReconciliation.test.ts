import {BehaviorSubject, Subject} from 'rxjs';

import {
  thumbnailReconcileRegistration,
  thumbnailRefreshRegistration,
  type ThumbnailRefreshContext,
} from '../../../features/profile/model/ThumbnailRefreshCommand';
import {
  THUMBNAIL_RECONCILE_PERIOD_MS,
  ThumbnailReconciliation,
} from '../../../features/profile/model/ThumbnailReconciliation';
import {FrameHandlerRegistry} from '../application/FrameHandlerRegistry';
import {RealtimeCommandExecutor} from '../application/RealtimeCommandExecutor';
import {RealtimeCommandFactory} from '../application/RealtimeCommandFactory';
import {RealtimeCommandPipeline} from '../application/RealtimeCommandPipeline';
import {systemRealtimeScheduler} from '../data/systemRealtimeScheduler';
import type {RealtimeCommandSession} from '../model/RealtimeCommand';
import type {
  RealtimeConnectionState,
  RealtimeFrame,
} from '../model/RealtimeEventSource';

const PERIOD = THUMBNAIL_RECONCILE_PERIOD_MS;
const COALESCE = 250;

function setup(options: {owner?: string; refreshOnFirstRetain?: boolean} = {}) {
  const frames = new Subject<RealtimeFrame>();
  const state = new BehaviorSubject<RealtimeConnectionState>({
    status: 'ready',
    generation: 1,
  });
  const source = {
    frames$: frames,
    connectionState$: state,
    start: jest.fn(),
    dispose: jest.fn(),
  };
  const refresh = jest.fn(async () => ({status: 'success' as const}));
  const reconcile = jest.fn(
    async (_username: string, _session: RealtimeCommandSession) => ({
      status: 'success' as const,
    }),
  );
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      thumbnailRefreshRegistration('ana'),
      thumbnailReconcileRegistration,
    ]),
  );
  const executor = new RealtimeCommandExecutor<ThumbnailRefreshContext>(
    systemRealtimeScheduler,
    session => ({
      session,
      clock: systemRealtimeScheduler,
      thumbnails: {refreshThumbnail: refresh},
      reconcileThumbnail: reconcile,
    }),
  );
  const pipeline = new RealtimeCommandPipeline(source, factory, executor);
  pipeline.start();
  const controller = new ThumbnailReconciliation(
    pipeline,
    systemRealtimeScheduler,
    options,
  );
  controller.setActive(true);
  return {
    controller,
    frames,
    state,
    refresh,
    reconcile,
    dispose: () => {
      controller.dispose();
      pipeline.dispose();
    },
  };
}

beforeEach(() => {
  jest.useFakeTimers();
  jest.setSystemTime(0);
});
afterEach(() => jest.useRealTimers());

it('deduplica referencias, excluye al dueño y espera tres horas para perfiles ajenos', async () => {
  const {controller, reconcile, dispose} = setup({owner: 'Ana'});
  const release = controller.retain(['Ana', 'ben']);
  const releaseBen = controller.retain(['BEN']);
  release();
  await jest.advanceTimersByTimeAsync(300_000);
  expect(reconcile).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(PERIOD - 300_000 + COALESCE);
  expect(reconcile.mock.calls.map(([username]) => username)).toEqual(['ben']);
  releaseBen();
  await jest.advanceTimersByTimeAsync(PERIOD * 2);
  expect(reconcile).toHaveBeenCalledTimes(1);
  dispose();
});

it('en una recarga comprueba de inmediato cada perfil ajeno visible una sola vez', async () => {
  const {controller, reconcile, dispose} = setup({
    owner: 'ana',
    refreshOnFirstRetain: true,
  });
  const release = controller.retain(['ana', 'ben']);
  controller.retain(['BEN']);
  await jest.advanceTimersByTimeAsync(COALESCE + 1);
  expect(reconcile.mock.calls.map(([username]) => username)).toEqual(['ben']);
  release();
  const releaseOther = controller.retain(['carla']);
  await jest.advanceTimersByTimeAsync(COALESCE + 1);
  releaseOther();
  controller.retain(['carla']);
  await jest.advanceTimersByTimeAsync(COALESCE + 1);
  expect(reconcile.mock.calls.map(([username]) => username)).toEqual([
    'ben',
    'carla',
  ]);
  dispose();
});

it('reintenta un fallo en el siguiente plazo y descarta comandos internos enviados por el socket', async () => {
  const {controller, frames, reconcile, dispose} = setup();
  controller.retain(['ana']);
  reconcile.mockRejectedValueOnce(new Error('sin red'));
  frames.next({type: 'thumbnail-reconcile', username: 'ana'});
  await jest.advanceTimersByTimeAsync(PERIOD - 1);
  expect(reconcile).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(1 + COALESCE);
  expect(reconcile).toHaveBeenCalledTimes(1);
  await jest.advanceTimersByTimeAsync(PERIOD - 1);
  expect(reconcile).toHaveBeenCalledTimes(1);
  await jest.advanceTimersByTimeAsync(1 + COALESCE);
  expect(reconcile).toHaveBeenCalledTimes(2);
  dispose();
});

it('al volver a primer plano reconcilia una vez y retira recursos que ya no se muestran', async () => {
  const {controller, reconcile, dispose} = setup();
  controller.retain(['ana']);
  const release = controller.retain(['ben']);
  controller.setActive(false);
  await jest.advanceTimersByTimeAsync(PERIOD * 3);
  expect(reconcile).not.toHaveBeenCalled();
  release();
  controller.setActive(true);
  await jest.advanceTimersByTimeAsync(COALESCE);
  expect(reconcile.mock.calls.map(([username]) => username)).toEqual(['ana']);
  dispose();
  await jest.advanceTimersByTimeAsync(PERIOD * 2);
  expect(reconcile).toHaveBeenCalledTimes(1);
});

it('reconectar y volver a primer plano conserva el plazo pendiente', async () => {
  const {controller, state, reconcile, dispose} = setup();
  controller.retain(['ana']);
  controller.setActive(false);
  state.next({status: 'disconnected', generation: 1});
  state.next({status: 'ready', generation: 2});
  state.next({status: 'ready', generation: 2});
  await jest.advanceTimersByTimeAsync(10_000);
  expect(reconcile).not.toHaveBeenCalled();
  controller.setActive(true);
  await jest.advanceTimersByTimeAsync(COALESCE);
  expect(reconcile).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(PERIOD - 10_000);
  expect(reconcile).toHaveBeenCalledTimes(1);
  dispose();
});

it('mantiene una sola reconciliacion en vuelo y aborta su sesion al cerrar', async () => {
  const {controller, state, reconcile, dispose} = setup();
  controller.retain(['ana']);
  let finish!: () => void;
  reconcile.mockImplementationOnce(async () => {
    await new Promise<void>(resolve => {
      finish = resolve;
    });
    return {status: 'success'};
  });
  await jest.advanceTimersByTimeAsync(PERIOD + COALESCE);
  const session = reconcile.mock.calls[0]![1];
  state.next({status: 'disconnected', generation: 1});
  state.next({status: 'ready', generation: 2});
  await jest.advanceTimersByTimeAsync(PERIOD * 2);
  expect(reconcile).toHaveBeenCalledTimes(1);
  dispose();
  expect(session.signal.aborted).toBe(true);
  finish();
  await jest.advanceTimersByTimeAsync(PERIOD * 2);
  expect(reconcile).toHaveBeenCalledTimes(1);
});
