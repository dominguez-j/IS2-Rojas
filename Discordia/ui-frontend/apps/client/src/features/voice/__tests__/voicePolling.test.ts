import {AppState, type AppStateStatus} from 'react-native';

import {MAX_POLL_BACKOFF_MS, startPoller} from '../viewmodel/voicePolling';

let appStateListener: ((state: AppStateStatus) => void) | null = null;
let currentAppState: AppStateStatus = 'active';

function setAppState(state: AppStateStatus) {
  currentAppState = state;
  appStateListener?.(state);
}

async function flushPromises() {
  for (let i = 0; i < 5; i += 1) await Promise.resolve();
}

/** Deja programar lo pendiente, avanza los timers y deja resolver las consultas que disparen. */
async function advance(ms: number) {
  await flushPromises();
  jest.advanceTimersByTime(ms);
  await flushPromises();
}

describe('startPoller', () => {
  beforeEach(() => {
    jest.useFakeTimers();
    currentAppState = 'active';
    Object.defineProperty(AppState, 'currentState', {
      configurable: true,
      get: () => currentAppState,
    });
    jest
      .spyOn(AppState, 'addEventListener')
      .mockImplementation((_event, listener) => {
        appStateListener = listener as (state: AppStateStatus) => void;
        return {remove: () => (appStateListener = null)};
      });
  });
  afterEach(() => {
    jest.restoreAllMocks();
    jest.useRealTimers();
  });

  it('consulta cada intervalo y deja de hacerlo al detenerlo', async () => {
    const poll = jest.fn(async () => 'continue' as const);
    const stop = startPoller({poll, intervalMs: 1000});

    await advance(1000);
    await advance(1000);
    expect(poll).toHaveBeenCalledTimes(2);

    stop();
    await advance(10_000);
    expect(poll).toHaveBeenCalledTimes(2);
    expect(appStateListener).toBeNull();
  });

  it('con immediate consulta apenas arranca', async () => {
    const poll = jest.fn(async () => 'continue' as const);
    startPoller({poll, intervalMs: 1000, immediate: true})();

    expect(poll).toHaveBeenCalledTimes(1);
  });

  it('se detiene solo cuando la consulta lo pide', async () => {
    const poll = jest.fn(async () => 'stop' as const);
    startPoller({poll, intervalMs: 1000});

    await advance(1000);
    await advance(10_000);

    expect(poll).toHaveBeenCalledTimes(1);
  });

  it('ante errores espacia las consultas hasta el techo y vuelve al ritmo al recuperarse', async () => {
    let failing = true;
    const poll = jest.fn(async () => {
      if (failing) throw new Error('503');
      return 'continue' as const;
    });
    const stop = startPoller({poll, intervalMs: 1000, immediate: true});
    expect(poll).toHaveBeenCalledTimes(1);

    // Tras 1 error espera 2 s; tras 2, 4 s.
    await advance(1999);
    expect(poll).toHaveBeenCalledTimes(1);
    await advance(1);
    expect(poll).toHaveBeenCalledTimes(2);
    await advance(4000);
    expect(poll).toHaveBeenCalledTimes(3);

    // Con muchos errores no pasa del techo.
    for (let i = 0; i < 10; i += 1) await advance(MAX_POLL_BACKOFF_MS);
    const before = poll.mock.calls.length;
    await advance(MAX_POLL_BACKOFF_MS);
    expect(poll).toHaveBeenCalledTimes(before + 1);

    failing = false;
    await advance(MAX_POLL_BACKOFF_MS);
    const recovered = poll.mock.calls.length;
    await advance(1000);
    expect(poll).toHaveBeenCalledTimes(recovered + 1);
    stop();
  });

  it('con la app oculta usa el intervalo espaciado', async () => {
    const poll = jest.fn(async () => 'continue' as const);
    const stop = startPoller({poll, intervalMs: 1000, hiddenIntervalMs: 5000});

    setAppState('background');
    await advance(4999);
    expect(poll).not.toHaveBeenCalled();
    await advance(1);
    expect(poll).toHaveBeenCalledTimes(1);
    stop();
  });

  it('con hiddenIntervalMs null se pausa oculta y consulta enseguida al volver', async () => {
    const poll = jest.fn(async () => 'continue' as const);
    const stop = startPoller({poll, intervalMs: 1000, hiddenIntervalMs: null});

    setAppState('background');
    await advance(60_000);
    expect(poll).not.toHaveBeenCalled();

    setAppState('active');
    await advance(0);
    expect(poll).toHaveBeenCalledTimes(1);
    await advance(1000);
    expect(poll).toHaveBeenCalledTimes(2);
    stop();
  });

  it('no superpone consultas: la próxima se programa cuando termina la anterior', async () => {
    let resolve: (() => void) | null = null;
    const poll = jest.fn(
      () =>
        new Promise<'continue'>(done => {
          resolve = () => done('continue');
        }),
    );
    const stop = startPoller({poll, intervalMs: 1000, immediate: true});

    await advance(10_000);
    expect(poll).toHaveBeenCalledTimes(1);

    resolve!();
    await advance(1000);
    expect(poll).toHaveBeenCalledTimes(2);
    stop();
  });
  describe('wake', () => {
    function wakeSource() {
      let listener: (() => void) | null = null;
      const unsubscribe = jest.fn(() => (listener = null));
      return {
        wake: (now: () => void) => {
          listener = now;
          return unsubscribe;
        },
        fire: () => listener?.(),
        unsubscribe,
      };
    }

    it('un aviso adelanta la consulta y reinicia el intervalo', async () => {
      const poll = jest.fn(async () => 'continue' as const);
      const source = wakeSource();
      const stop = startPoller({poll, intervalMs: 30_000, wake: source.wake});

      await advance(5000);
      expect(poll).not.toHaveBeenCalled();
      source.fire();
      await advance(0);
      expect(poll).toHaveBeenCalledTimes(1);

      await advance(29_999);
      expect(poll).toHaveBeenCalledTimes(1);
      await advance(1);
      expect(poll).toHaveBeenCalledTimes(2);
      stop();
    });

    it('un aviso durante una consulta dispara otra apenas termina', async () => {
      let resolve: (() => void) | null = null;
      const poll = jest
        .fn<Promise<'continue'>, []>()
        .mockImplementationOnce(
          () =>
            new Promise<'continue'>(done => {
              resolve = () => done('continue');
            }),
        )
        .mockResolvedValue('continue');
      const source = wakeSource();
      const stop = startPoller({
        poll,
        intervalMs: 30_000,
        immediate: true,
        wake: source.wake,
      });
      await advance(0);
      expect(poll).toHaveBeenCalledTimes(1);

      source.fire();
      source.fire();
      resolve!();
      await advance(0);

      expect(poll).toHaveBeenCalledTimes(2);
      stop();
    });

    it('con la app oculta y pausado, un aviso igual consulta', async () => {
      const poll = jest.fn(async () => 'continue' as const);
      const source = wakeSource();
      const stop = startPoller({
        poll,
        intervalMs: 1000,
        hiddenIntervalMs: null,
        wake: source.wake,
      });
      setAppState('background');

      source.fire();
      await advance(0);

      expect(poll).toHaveBeenCalledTimes(1);
      stop();
    });

    it('al detenerse deja de escuchar los avisos', async () => {
      const poll = jest.fn(async () => 'stop' as const);
      const source = wakeSource();
      startPoller({poll, intervalMs: 1000, immediate: true, wake: source.wake});
      await advance(0);

      expect(source.unsubscribe).toHaveBeenCalledTimes(1);
      source.fire();
      await advance(0);
      expect(poll).toHaveBeenCalledTimes(1);
    });
  });
});
