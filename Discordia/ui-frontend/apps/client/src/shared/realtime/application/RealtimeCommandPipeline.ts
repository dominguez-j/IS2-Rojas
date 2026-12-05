import type {Observable, Subscription} from 'rxjs';

import type {
  RealtimeCommandContext,
  RealtimeCommandRuntime,
  RealtimeCommandResult,
  RealtimeInput,
} from '../model/RealtimeCommand';
import type {RealtimeEventSource} from '../model/RealtimeEventSource';
import type {RealtimeCommandExecutor} from './RealtimeCommandExecutor';
import type {RealtimeCommandFactory} from './RealtimeCommandFactory';

/** Une la fuente push, la factory y el ejecutor; no interpreta tipos de negocio. */
export class RealtimeCommandPipeline<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> implements RealtimeCommandRuntime {
  private subscription: Subscription | null = null;
  private started = false;
  private disposed = false;
  readonly results$: Observable<RealtimeCommandResult>;

  constructor(
    private readonly source: RealtimeEventSource,
    private readonly factory: RealtimeCommandFactory<Context>,
    private readonly executor: RealtimeCommandExecutor<Context>,
  ) {
    this.results$ = executor.results$;
  }

  start(): void {
    if (this.disposed || this.started) return;
    this.started = true;
    this.subscription = this.source.frames$.subscribe({
      next: payload => {
        this.dispatch({origin: 'socket', payload});
      },
      error: () => this.dispose(),
      complete: () => this.dispose(),
    });
  }

  dispatch(input: RealtimeInput): boolean {
    if (!this.started || this.disposed) return false;
    try {
      const command = this.factory.create(input);
      return command ? this.executor.enqueue(command) : false;
    } catch {
      return false;
    }
  }

  dispose(): void {
    if (this.disposed) return;
    this.disposed = true;
    this.subscription?.unsubscribe();
    this.subscription = null;
    this.executor.dispose();
  }
}
