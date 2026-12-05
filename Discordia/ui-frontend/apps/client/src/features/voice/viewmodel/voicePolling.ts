import {AppState} from 'react-native';

/** Techo del backoff ante errores: con el backend caído no se insiste más seguido que esto. */
export const MAX_POLL_BACKOFF_MS = 60_000;

/** Qué hacer después de una consulta exitosa. */
export type PollOutcome = 'continue' | 'stop';

export interface PollerOptions {
  /** Consulta a repetir. Si rechaza, la próxima se espacia con backoff exponencial. */
  poll: () => Promise<PollOutcome>;
  /** Espera entre consultas con la app visible. */
  intervalMs: number;
  /**
   * Espera con la app oculta (pestaña en segundo plano o app en background).
   * `null` pausa el sondeo hasta que vuelva a estar visible. Por defecto, igual que `intervalMs`.
   */
  hiddenIntervalMs?: number | null;
  /** Consultar apenas arranca en lugar de esperar el primer intervalo. */
  immediate?: boolean;
  maxBackoffMs?: number;
  /**
   * Avisos que piden consultar ya, sin esperar el intervalo (p. ej. un frame del websocket).
   * Recibe la función que adelanta la consulta y devuelve cómo desuscribirse. Un aviso que llega
   * con una consulta en curso dispara otra apenas termina, para no perder el cambio.
   */
  wake?: (now: () => void) => () => void;
}

// En web, react-native-web implementa AppState con la visibilidad de la pestaña
// (`visibilitychange`), así que la misma API cubre pestaña oculta y app en background.
function isForeground(): boolean {
  return (
    AppState.currentState !== 'background' &&
    AppState.currentState !== 'inactive'
  );
}

function subscribeToForeground(
  onChange: (foreground: boolean) => void,
): () => void {
  const subscription = AppState.addEventListener('change', state =>
    onChange(state === 'active'),
  );
  return () => subscription.remove();
}

/**
 * Sondeo que no se superpone (la próxima consulta se programa recién cuando termina la
 * anterior), se espacia ante errores, baja el ritmo o se pausa con la app oculta y se
 * detiene cuando la consulta lo pide. Devuelve la función para detenerlo.
 */
export function startPoller({
  poll,
  intervalMs,
  hiddenIntervalMs = intervalMs,
  immediate = false,
  maxBackoffMs = MAX_POLL_BACKOFF_MS,
  wake,
}: PollerOptions): () => void {
  let stopped = false;
  let running = false;
  let wokenWhileRunning = false;
  let unsubscribeWake: () => void = () => {};
  let failures = 0;
  let foreground = isForeground();
  let timer: ReturnType<typeof setTimeout> | null = null;

  const clear = () => {
    if (timer !== null) clearTimeout(timer);
    timer = null;
  };

  const nextDelay = (): number | null => {
    const base = foreground ? intervalMs : hiddenIntervalMs;
    if (base === null) return null;
    if (failures === 0) return base;
    return Math.min(
      base * 2 ** Math.min(failures, 10),
      Math.max(base, maxBackoffMs),
    );
  };

  const schedule = () => {
    clear();
    if (stopped) return;
    const delay = nextDelay();
    if (delay !== null) timer = setTimeout(() => void tick(), delay);
  };

  const stop = () => {
    stopped = true;
    clear();
    unsubscribe();
    unsubscribeWake();
  };

  const tick = async () => {
    timer = null;
    if (stopped || running) return;
    running = true;
    try {
      const outcome = await poll();
      failures = 0;
      if (outcome === 'stop') {
        stop();
        return;
      }
    } catch {
      failures += 1;
    } finally {
      running = false;
    }
    if (wokenWhileRunning && !stopped) {
      wokenWhileRunning = false;
      void tick();
      return;
    }
    schedule();
  };

  const unsubscribe = subscribeToForeground(next => {
    const wasForeground = foreground;
    foreground = next;
    // Si hay una consulta en curso, al terminar ya programa la siguiente con el ritmo nuevo.
    if (stopped || running) return;
    if (next && !wasForeground) {
      // Al volver a la app se consulta enseguida: lo que pasó mientras estaba oculta se ve ya.
      clear();
      void tick();
    } else if (!next && wasForeground) {
      schedule();
    }
  });

  if (wake) {
    unsubscribeWake = wake(() => {
      if (stopped) return;
      if (running) {
        wokenWhileRunning = true;
        return;
      }
      clear();
      void tick();
    });
  }

  if (immediate) void tick();
  else schedule();

  return stop;
}
