import {BehaviorSubject, Observable, Subject} from 'rxjs';

import {
  MessagingSocket,
  type MessagingSocketOptions,
  type WebSocketLike,
} from '../../../features/server/data/MessagingSocket';
import type {
  RealtimeConnectionState,
  RealtimeEventSource,
  RealtimeFrame,
} from '../model/RealtimeEventSource';

function decodeFrame(data: unknown): RealtimeFrame | null {
  if (typeof data !== 'string') return null;
  try {
    const parsed: unknown = JSON.parse(data);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed))
      return null;
    const frame = parsed as Record<string, unknown>;
    return typeof frame.type === 'string' ? Object.freeze(frame) : null;
  } catch {
    return null;
  }
}

/**
 * Fachada reactiva sobre el transporte existente. Decora su WebSocketLike sin
 * cambiar MessagingSocket: conserva refresh de sesión, backoff y cierre.
 *
 * RealtimeProvider posee la instancia por sesión. Los consumidores de chat
 * reciben messagingSocket: es el mismo cliente que usa esta fuente, no otra
 * conexión. Solo el propietario del runtime debe llamar dispose.
 */
export class ReactiveMessagingSocket implements RealtimeEventSource {
  private readonly incoming = new Subject<RealtimeFrame>();
  private readonly states = new BehaviorSubject<RealtimeConnectionState>({
    status: 'idle',
    generation: 0,
  });
  private readonly client: MessagingSocket;
  private readonly createSocket: (url: string) => WebSocketLike;
  private current: WebSocketBridge | null = null;
  private generation = 0;
  private disposed = false;
  private started = false;
  private releaseInterest: (() => void) | null = null;

  readonly frames$ = new Observable<RealtimeFrame>(observer => {
    if (this.disposed) {
      observer.complete();
      return;
    }
    const subscription = this.incoming.subscribe(observer);
    this.start();
    return () => subscription.unsubscribe();
  });

  /** El estado se reproduce para observarlo; los frames no tienen replay. */
  readonly connectionState$ = this.states.asObservable();

  constructor(options: MessagingSocketOptions) {
    this.createSocket =
      options.createSocket ??
      (url => new WebSocket(url) as unknown as WebSocketLike);
    this.client = new MessagingSocket({
      ...options,
      createSocket: url => this.createBridge(url),
    });
  }

  /** Transporte compartido con los repositories de chat durante la migración. */
  get messagingSocket(): MessagingSocket {
    return this.client;
  }

  start(): void {
    if (this.started || this.disposed) return;
    this.started = true;
    // El transporte ya reconecta cuando existe un interés de actividad. Este
    // interés de vida no ejecuta lógica de chat ni consume el futuro pipeline.
    const release = this.client.onActivity(() => undefined);
    if (this.disposed) release();
    else this.releaseInterest = release;
  }

  dispose(): void {
    if (this.disposed) return;
    this.disposed = true;
    this.generation += 1;
    this.releaseInterest?.();
    this.releaseInterest = null;
    this.current = null;
    this.client.close();
    this.publishState('closed');
    this.incoming.complete();
    this.states.complete();
  }

  private createBridge(url: string): WebSocketLike {
    const bridge = new WebSocketBridge(this.createSocket(url));
    const generation = ++this.generation;
    this.current = bridge;
    const active = () =>
      !this.disposed &&
      this.current === bridge &&
      this.generation === generation;
    this.publishState('connecting');
    // Un observador del estado puede cerrar el runtime sincrónicamente durante
    // createSocket, antes de que el cliente heredado haya guardado su referencia.
    if (!active()) {
      bridge.close(1000, 'runtime disposed');
      return bridge;
    }
    bridge.wire.onopen = () => {
      if (active()) bridge.onopen?.();
    };
    bridge.wire.onerror = event => {
      if (active()) bridge.onerror?.(event);
    };
    bridge.wire.onmessage = event => {
      if (!active()) return;
      const frame = decodeFrame(event.data);
      if (!frame) return;
      // El parser del cliente heredado se conserva para no reescribir el protocolo
      // del chat. El pipeline reactivo recibe el objeto ya decodificado.
      try {
        bridge.onmessage?.(event);
      } catch {
        /* Aislar el stream de callbacks heredados. */
      }
      if (!active()) return;
      if (frame.type === 'ready' && this.states.value.status !== 'ready')
        this.publishState('ready');
      this.incoming.next(frame);
    };
    bridge.wire.onclose = event => {
      if (!active()) return;
      this.current = null;
      this.publishState('disconnected');
      bridge.onclose?.(event);
    };
    return bridge;
  }

  private publishState(status: RealtimeConnectionState['status']): void {
    this.states.next(Object.freeze({status, generation: this.generation}));
  }
}

/** Aísla los callbacks que asigna el cliente heredado de los del socket físico. */
class WebSocketBridge implements WebSocketLike {
  onopen: WebSocketLike['onopen'] = null;
  onmessage: WebSocketLike['onmessage'] = null;
  onclose: WebSocketLike['onclose'] = null;
  onerror: WebSocketLike['onerror'] = null;
  constructor(readonly wire: WebSocketLike) {}
  send(data: string): void {
    this.wire.send(data);
  }
  close(code?: number, reason?: string): void {
    this.wire.close(code, reason);
  }
}
