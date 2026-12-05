import type {RealtimeCommandScheduler} from '../model/RealtimeCommand';

/** Reloj y timers universales; se reemplaza por un scheduler controlado en pruebas. */
export const systemRealtimeScheduler: RealtimeCommandScheduler = {
  now: () => Date.now(),
  schedule: (work, delayMs) => {
    const timer = setTimeout(work, delayMs);
    return () => clearTimeout(timer);
  },
};
