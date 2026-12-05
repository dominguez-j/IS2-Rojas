import type {Observable} from 'rxjs';

export type RealtimeFrame = Readonly<Record<string, unknown>>;
export type RealtimeConnectionState = Readonly<{
  status: 'idle' | 'connecting' | 'ready' | 'disconnected' | 'closed';
  generation: number;
}>;

/** Fuente push por runtime; no interpreta comandos ni mantiene estado de negocio. */
export interface RealtimeEventSource {
  readonly frames$: Observable<RealtimeFrame>;
  readonly connectionState$: Observable<RealtimeConnectionState>;
  start(): void;
  dispose(): void;
}
