import {RealtimeCommandExecutor} from '../application/RealtimeCommandExecutor';
import {systemRealtimeScheduler} from '../data/systemRealtimeScheduler';
import type {
  RealtimeCommand,
  RealtimeCommandContext,
  RealtimeCommandResult,
} from '../model/RealtimeCommand';

function deferred() {
  let resolve!: () => void;
  const promise = new Promise<void>(done => {
    resolve = done;
  });
  return {promise, resolve};
}
function command(
  key: string,
  execute = jest.fn(async () => ({status: 'success' as const})),
  scheduling: 'coalesce' | 'fifo' = 'coalesce',
  priority = 0,
): RealtimeCommand {
  return {key, execute, scheduling, priority};
}
function setup(options = {}) {
  let context!: RealtimeCommandContext;
  const executor = new RealtimeCommandExecutor(
    systemRealtimeScheduler,
    session => {
      context = {session, clock: systemRealtimeScheduler};
      return context;
    },
    options,
  );
  const results: RealtimeCommandResult[] = [];
  executor.results$.subscribe(value => results.push(value));
  return {executor, results, context};
}
const settle = async () => {
  await Promise.resolve();
  await Promise.resolve();
  await Promise.resolve();
};
beforeEach(() => {
  jest.useFakeTimers();
  jest.setSystemTime(0);
});
afterEach(() => {
  jest.clearAllTimers();
  jest.useRealTimers();
});

it('agrupa por clave a los 250 ms de silencio y conserva la última intención', async () => {
  const {executor, results} = setup();
  const a = jest.fn(async () => ({status: 'success' as const}));
  const b = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('resource:a', a));
  await jest.advanceTimersByTimeAsync(100);
  executor.enqueue(command('resource:a', b));
  await jest.advanceTimersByTimeAsync(249);
  expect(a).not.toHaveBeenCalled();
  expect(b).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(1);
  expect(a).not.toHaveBeenCalled();
  expect(b).toHaveBeenCalledTimes(1);
  expect(results).toEqual([{key: 'resource:a', status: 'success'}]);
  executor.dispose();
});

it('no posterga un intento más de un segundo con tráfico continuo', async () => {
  const {executor} = setup();
  const execute = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('a', execute));
  for (let index = 0; index < 4; index++) {
    await jest.advanceTimersByTimeAsync(200);
    executor.enqueue(command('a', execute));
  }
  expect(execute).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(200);
  expect(execute).toHaveBeenCalledTimes(1);
  executor.dispose();
});

it('permite claves distintas en paralelo y conserva una intención extra durante una ejecución', async () => {
  const {executor} = setup({maxConcurrency: 2, quietMs: 0, maxWaitMs: 0});
  const gateA = deferred(),
    gateB = deferred();
  const a = jest.fn(async () => {
    await gateA.promise;
    return {status: 'success' as const};
  });
  const b = jest.fn(async () => {
    await gateB.promise;
    return {status: 'success' as const};
  });
  const extra = jest.fn(async () => ({status: 'success' as const}));
  const stale = jest.fn(async () => ({status: 'success' as const}));
  const c = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('a', a));
  executor.enqueue(command('b', b));
  executor.enqueue(command('c', c));
  executor.enqueue(command('a', stale));
  executor.enqueue(command('a', extra));
  expect(a).toHaveBeenCalledTimes(1);
  expect(b).toHaveBeenCalledTimes(1);
  expect(c).not.toHaveBeenCalled();
  expect(extra).not.toHaveBeenCalled();
  gateA.resolve();
  await settle();
  expect(c).toHaveBeenCalledTimes(1);
  expect(extra).toHaveBeenCalledTimes(1);
  expect(stale).not.toHaveBeenCalled();
  gateB.resolve();
  await settle();
  executor.dispose();
});

it('una clave nueva no reinicia el debounce de otra', async () => {
  const {executor} = setup();
  const a = jest.fn(async () => ({status: 'success' as const}));
  const b = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('a', a));
  await jest.advanceTimersByTimeAsync(200);
  executor.enqueue(command('b', b));
  await jest.advanceTimersByTimeAsync(50);
  expect(a).toHaveBeenCalledTimes(1);
  expect(b).not.toHaveBeenCalled();
  await jest.advanceTimersByTimeAsync(200);
  expect(b).toHaveBeenCalledTimes(1);
  executor.dispose();
});

it('conserva cada comando FIFO y su orden por recurso, sin agruparlos', async () => {
  const {executor} = setup({maxConcurrency: 1});
  const gate = deferred();
  const order: number[] = [];
  const one = jest.fn(async () => {
    order.push(1);
    await gate.promise;
    return {status: 'success' as const};
  });
  const two = jest.fn(async () => {
    order.push(2);
    return {status: 'success' as const};
  });
  const three = jest.fn(async () => {
    order.push(3);
    return {status: 'success' as const};
  });
  executor.enqueue(command('a', one, 'fifo'));
  executor.enqueue(command('a', two, 'fifo'));
  executor.enqueue(command('a', three, 'fifo'));
  expect(order).toEqual([1]);
  gate.resolve();
  await settle();
  await settle();
  expect(order).toEqual([1, 2, 3]);
  executor.dispose();
});

it('prioriza trabajo listo sin interrumpir el que ya está en vuelo', async () => {
  const {executor} = setup({maxConcurrency: 1, quietMs: 0, maxWaitMs: 0});
  const gate = deferred();
  const order: string[] = [];
  executor.enqueue(
    command(
      'busy',
      jest.fn(async () => {
        await gate.promise;
        return {status: 'success' as const};
      }),
      'fifo',
    ),
  );
  executor.enqueue(
    command(
      'low',
      jest.fn(async () => {
        order.push('low');
        return {status: 'success' as const};
      }),
    ),
  );
  executor.enqueue(
    command(
      'high',
      jest.fn(async () => {
        order.push('high');
        return {status: 'success' as const};
      }),
      'coalesce',
      10,
    ),
  );
  expect(order).toEqual([]);
  gate.resolve();
  await settle();
  await settle();
  expect(order).toEqual(['high', 'low']);
  executor.dispose();
});

it('un fallo no detiene los trabajos siguientes ni expone la excepción en resultados', async () => {
  const {executor, results} = setup({maxConcurrency: 1});
  executor.enqueue(
    command(
      'a',
      jest.fn(async () => {
        throw new Error('sensitive detail');
      }),
      'fifo',
    ),
  );
  executor.enqueue(
    command(
      'b',
      jest.fn(async () => ({status: 'success' as const})),
      'fifo',
    ),
  );
  await settle();
  await settle();
  expect(results).toEqual([
    {key: 'a', status: 'failed'},
    {key: 'b', status: 'success'},
  ]);
  executor.dispose();
});

it('dispose aborta el scope, cancela pendientes y bloquea commits y resultados tardíos', async () => {
  const {executor, context, results} = setup({
    maxConcurrency: 1,
    quietMs: 0,
    maxWaitMs: 0,
  });
  const gate = deferred();
  const write = jest.fn();
  const a = jest.fn(async () => {
    await gate.promise;
    context.session.commit(write);
    return {status: 'success' as const};
  });
  const b = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('a', a));
  executor.enqueue(command('b', b));
  executor.dispose();
  executor.dispose();
  gate.resolve();
  await settle();
  expect(context.session.signal.aborted).toBe(true);
  expect(context.session.isActive()).toBe(false);
  expect(write).not.toHaveBeenCalled();
  expect(b).not.toHaveBeenCalled();
  expect(results).toEqual([
    {key: 'a', status: 'cancelled'},
    {key: 'b', status: 'cancelled'},
  ]);
  expect(executor.enqueue(command('c'))).toBe(false);
});

it('cancela el timeout de agrupación al disponer el ejecutor', async () => {
  const {executor} = setup();
  const execute = jest.fn(async () => ({status: 'success' as const}));
  executor.enqueue(command('a', execute));
  executor.dispose();
  await jest.advanceTimersByTimeAsync(2000);
  expect(execute).not.toHaveBeenCalled();
});

it('valida configuración y evita mezclar políticas dentro del mismo recurso activo', () => {
  for (const options of [
    {maxConcurrency: 0},
    {maxConcurrency: 1.5},
    {quietMs: -1},
    {maxWaitMs: Infinity},
    {quietMs: 250, maxWaitMs: 10},
  ]) {
    expect(() => setup(options)).toThrow(RangeError);
  }
  const {executor} = setup();
  expect(executor.enqueue(command('a'))).toBe(true);
  expect(executor.enqueue(command('a', undefined, 'fifo'))).toBe(false);
  expect(executor.enqueue(command(' '))).toBe(false);
  executor.dispose();
});
