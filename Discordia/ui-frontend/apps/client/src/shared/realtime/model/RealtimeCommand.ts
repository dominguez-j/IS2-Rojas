import type {Observable} from 'rxjs';

export type RealtimeOrigin = 'socket' | 'timer' | 'lifecycle';
export type RealtimeInput = Readonly<{
  origin: RealtimeOrigin;
  payload: unknown;
}>;

export interface RealtimeClock {
  now(): number;
}
export interface RealtimeCommandScheduler extends RealtimeClock {
  /** El callback se programa, nunca se ejecuta sincrónicamente en esta llamada. */
  schedule(work: () => void, delayMs: number): () => void;
}

export interface RealtimeCommandSession {
  readonly signal: AbortSignal;
  isActive(): boolean;
  /** Solo escrituras síncronas del store; el comando debe usar este guard tras await. */
  commit(write: () => void): boolean;
}

/** Las capacidades futuras se agregan mediante una extensión tipada de este contexto. */
export interface RealtimeCommandContext {
  readonly session: RealtimeCommandSession;
  readonly clock: RealtimeClock;
}
export type CommandOutcome = Readonly<{
  status: 'success' | 'failed' | 'cancelled';
}>;
export type RealtimeCommandResult = Readonly<{key: string} & CommandOutcome>;

export interface RealtimeCommand<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> {
  readonly key: string;
  readonly scheduling: 'coalesce' | 'fifo';
  readonly priority?: number;
  execute(context: Context): Promise<CommandOutcome>;
}

export interface FrameCommandHandler<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> {
  /** Valida y construye, sin ejecutar el comando ni consultar el backend. */
  createCommand(input: unknown): RealtimeCommand<Context> | null;
}
export type FrameHandlerRegistration<
  Context extends RealtimeCommandContext = RealtimeCommandContext,
> = Readonly<{
  origin: RealtimeOrigin;
  type: string;
  handler: FrameCommandHandler<Context>;
}>;

/** Puerto local para entradas internas; no expone el cierre del ejecutor a las vistas. */
export interface RealtimeCommandDispatcher {
  readonly results$: Observable<RealtimeCommandResult>;
  dispatch(input: RealtimeInput): boolean;
}

/** Puerto del propietario de sesión; las vistas solo reciben RealtimeCommandDispatcher. */
export interface RealtimeCommandRuntime extends RealtimeCommandDispatcher {
  start(): void;
  dispose(): void;
}
