import type {RealtimeCommandScheduler} from '../model/RealtimeCommand';

const DEFAULT_PERIOD_MS = 300_000;
const MIN_PERIOD_MS = 1_000;

export class PeriodicEventDispatcher {
  private running = false;
  private cancelTimer: (() => void) | undefined;

  constructor(
    private readonly scheduler: Pick<RealtimeCommandScheduler, 'schedule'>,
    private readonly dispatch: () => void,
    private readonly periodMs = DEFAULT_PERIOD_MS,
  ) {
    if (!Number.isFinite(periodMs) || periodMs < MIN_PERIOD_MS) {
      throw new RangeError('El período debe ser de al menos un segundo.');
    }
  }

  start(): void {
    if (this.running) return;
    this.running = true;
    this.reset();
  }

  stop(): void {
    this.running = false;
    this.cancelTimer?.();
    this.cancelTimer = undefined;
  }

  reset(): void {
    if (!this.running) return;
    this.cancelTimer?.();
    this.cancelTimer = this.scheduler.schedule(() => {
      this.cancelTimer = undefined;
      try {
        this.dispatch();
      } finally {
        if (!this.cancelTimer) this.reset();
      }
    }, this.periodMs);
  }
}
