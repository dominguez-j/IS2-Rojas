import {Subscription} from 'rxjs';
import {z} from 'zod';

import type {
  RealtimeEventSource,
  RealtimeFrame,
} from '../model/RealtimeEventSource';

export interface ServerWatchTransport {
  sendServerWatch(serverId: string | null): string;
}

const WATCH_TIMEOUT_MS = 10_000;
const serverIdSchema = z.guid().nullable();

export class ServerInterestController {
  private readonly subscriptions = new Subscription();
  private desired: string | null = null;
  private confirmed: string | null | undefined;
  private ready = false;
  private disposed = false;
  private onFailure?: () => void;
  private pending?: {
    id: string;
    serverId: string | null;
    timeout: ReturnType<typeof setTimeout>;
    onFailure?: () => void;
  };

  constructor(
    source: RealtimeEventSource,
    private readonly transport: ServerWatchTransport,
  ) {
    this.subscriptions.add(
      source.frames$.subscribe(frame => this.handleFrame(frame)),
    );
    this.subscriptions.add(
      source.connectionState$.subscribe(({status}) => {
        const ready = status === 'ready';
        if (ready === this.ready) return;
        this.ready = ready;
        this.confirmed = ready ? null : undefined;
        this.clearPending();
        if (ready && this.desired !== null) this.send();
      }),
    );
  }

  select(serverId: string | null, onFailure?: () => void): void {
    if (this.disposed) return;
    const parsed = serverIdSchema.safeParse(serverId);
    if (!parsed.success) {
      onFailure?.();
      return;
    }
    const next = parsed.data?.toLowerCase() ?? null;
    if (this.desired === next) return;
    this.desired = next;
    this.onFailure = onFailure;
    this.clearPending();
    if (this.ready) this.send();
  }

  retry(): void {
    if (this.ready && !this.pending && this.confirmed !== this.desired)
      this.send();
  }

  dispose(): void {
    this.disposed = true;
    this.clearPending();
    this.subscriptions.unsubscribe();
    this.onFailure = undefined;
  }

  private send(): void {
    const serverId = this.desired;
    const onFailure = this.onFailure;
    this.onFailure = undefined;
    this.confirmed = undefined;
    try {
      const id = this.transport.sendServerWatch(serverId);
      const timeout = setTimeout(() => this.fail(onFailure), WATCH_TIMEOUT_MS);
      this.pending = {id, serverId, timeout, onFailure};
    } catch {
      onFailure?.();
    }
  }

  private handleFrame(frame: RealtimeFrame): void {
    const pending = this.pending;
    if (!pending || frame.requestId !== pending.id) return;
    if (
      frame.type === 'server.watch.set.ack' &&
      frame.serverId === pending.serverId
    ) {
      this.confirmed = pending.serverId;
      this.clearPending();
    } else if (frame.type === 'error') {
      this.fail(pending.onFailure);
    }
  }

  private fail(report?: () => void): void {
    this.clearPending();
    report?.();
  }

  private clearPending(): void {
    if (this.pending) clearTimeout(this.pending.timeout);
    this.pending = undefined;
  }
}
