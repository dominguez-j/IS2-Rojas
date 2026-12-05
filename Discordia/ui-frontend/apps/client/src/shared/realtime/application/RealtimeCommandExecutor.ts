import {Subject} from 'rxjs';

import type {
  CommandOutcome,
  RealtimeCommand,
  RealtimeCommandContext,
  RealtimeCommandResult,
  RealtimeCommandScheduler,
  RealtimeCommandSession,
} from '../model/RealtimeCommand';

export type RealtimeExecutorOptions = Readonly<{
  maxConcurrency?: number;
  quietMs?: number;
  maxWaitMs?: number;
}>;

type Pending<Context extends RealtimeCommandContext> = {
  command: RealtimeCommand<Context>;
  firstAt: number;
  readyAt: number;
  order: number;
};
type Lane<Context extends RealtimeCommandContext> = {
  key: string;
  scheduling: RealtimeCommand<Context>['scheduling'];
  running: Pending<Context> | null;
  pending: Pending<Context>[];
};

/**
 * Una ejecución por recurso y concurrencia acotada entre recursos. Coalesce
 * retiene solo la última intención pendiente; FIFO conserva cada efecto.
 */
export class RealtimeCommandExecutor<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> {
  private readonly lanes = new Map<string, Lane<Context>>();
  private readonly results = new Subject<RealtimeCommandResult>();
  readonly results$ = this.results.asObservable();
  private readonly abort = new AbortController();
  private readonly context: Context;
  private readonly maxConcurrency: number;
  private readonly quietMs: number;
  private readonly maxWaitMs: number;
  private active = 0;
  private order = 0;
  private disposed = false;
  private draining = false;
  private cancelWakeup: (() => void) | null = null;

  constructor(
    private readonly scheduler: RealtimeCommandScheduler,
    createContext: (session: RealtimeCommandSession) => Context,
    options: RealtimeExecutorOptions = {},
  ) {
    this.maxConcurrency = options.maxConcurrency ?? 4;
    this.quietMs = options.quietMs ?? 250;
    this.maxWaitMs = options.maxWaitMs ?? 1000;
    if (
      !Number.isInteger(this.maxConcurrency) ||
      this.maxConcurrency < 1 ||
      !Number.isFinite(this.quietMs) ||
      this.quietMs < 0 ||
      !Number.isFinite(this.maxWaitMs) ||
      this.maxWaitMs < this.quietMs
    ) {
      throw new RangeError(
        'Concurrencia o ventana de agrupación realtime inválida.',
      );
    }
    const session: RealtimeCommandSession = Object.freeze({
      signal: this.abort.signal,
      isActive: () => !this.disposed,
      commit: (write: () => void) => {
        if (this.disposed) return false;
        write();
        return true;
      },
    });
    this.context = createContext(session);
  }

  enqueue(command: RealtimeCommand<Context>): boolean {
    if (
      this.disposed ||
      !command ||
      typeof command.key !== 'string' ||
      !command.key.trim() ||
      !['coalesce', 'fifo'].includes(command.scheduling) ||
      typeof command.execute !== 'function' ||
      !Number.isFinite(command.priority ?? 0)
    )
      return false;
    let lane = this.lanes.get(command.key);
    if (lane && lane.scheduling !== command.scheduling) return false;
    if (!lane) {
      lane = {
        key: command.key,
        scheduling: command.scheduling,
        running: null,
        pending: [],
      };
      this.lanes.set(command.key, lane);
    }
    const now = this.scheduler.now();
    if (lane.scheduling === 'coalesce') {
      const pending = lane.pending[0];
      if (pending) {
        pending.command = command;
        pending.readyAt = Math.min(
          now + this.quietMs,
          pending.firstAt + this.maxWaitMs,
        );
      } else {
        lane.pending.push({
          command,
          firstAt: now,
          readyAt: now + this.quietMs,
          order: this.order++,
        });
      }
    } else {
      lane.pending.push({
        command,
        firstAt: now,
        readyAt: now,
        order: this.order++,
      });
    }
    this.drain();
    return true;
  }

  dispose(): void {
    if (this.disposed) return;
    this.disposed = true;
    this.cancelWakeup?.();
    this.cancelWakeup = null;
    this.abort.abort();
    for (const lane of this.lanes.values()) {
      if (lane.running) this.results.next({key: lane.key, status: 'cancelled'});
      lane.pending.forEach(() =>
        this.results.next({key: lane.key, status: 'cancelled'}),
      );
    }
    this.lanes.clear();
    this.results.complete();
  }

  private drain(): void {
    if (this.disposed || this.draining) return;
    this.draining = true;
    this.cancelWakeup?.();
    this.cancelWakeup = null;
    try {
      while (!this.disposed && this.active < this.maxConcurrency) {
        const now = this.scheduler.now();
        const ready = [...this.lanes.values()].filter(lane => {
          const pending = lane.pending[0];
          return (
            !lane.running && pending !== undefined && pending.readyAt <= now
          );
        });
        ready.sort(
          (a, b) =>
            (b.pending[0]!.command.priority ?? 0) -
              (a.pending[0]!.command.priority ?? 0) ||
            a.pending[0]!.order - b.pending[0]!.order,
        );
        const lane = ready[0];
        if (!lane) break;
        const pending = lane.pending.shift()!;
        lane.running = pending;
        this.active += 1;
        void this.run(lane, pending);
      }
      if (!this.disposed && this.active < this.maxConcurrency)
        this.scheduleNextWakeup();
    } finally {
      this.draining = false;
    }
  }

  private scheduleNextWakeup(): void {
    const waiting = [...this.lanes.values()].filter(
      lane => !lane.running && lane.pending.length > 0,
    );
    if (waiting.length === 0) return;
    const at = Math.min(...waiting.map(lane => lane.pending[0]!.readyAt));
    this.cancelWakeup = this.scheduler.schedule(
      () => {
        this.cancelWakeup = null;
        this.drain();
      },
      Math.max(0, at - this.scheduler.now()),
    );
  }

  private async run(
    lane: Lane<Context>,
    pending: Pending<Context>,
  ): Promise<void> {
    try {
      let outcome: CommandOutcome;
      try {
        outcome = await pending.command.execute(this.context);
        if (
          !outcome ||
          !['success', 'failed', 'cancelled'].includes(outcome.status)
        )
          outcome = {status: 'failed'};
      } catch {
        outcome = {status: 'failed'};
      }
      if (!this.disposed)
        this.results.next({key: lane.key, status: outcome.status});
    } finally {
      lane.running = null;
      this.active -= 1;
      if (lane.pending.length === 0) this.lanes.delete(lane.key);
      this.drain();
    }
  }
}
