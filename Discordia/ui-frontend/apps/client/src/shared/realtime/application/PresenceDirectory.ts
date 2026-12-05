import {signal} from '@preact/signals-react';
import {Subscription} from 'rxjs';
import {z} from 'zod';
import {PRESENCE_QUERY_LIMIT, type PresenceStatus} from '@discordia/contracts';

import type {RealtimeEventSource} from '../model/RealtimeEventSource';

const refreshSchema = z.object({
  type: z.literal('presence-refresh'),
  username: z.string().min(1),
});

type QueryPresence = (
  usernames: readonly string[],
) => Promise<Record<string, PresenceStatus>>;

const normalize = (username: string) => username.trim().toLowerCase();

/**
 * Estado de actividad de los usuarios que la app está mostrando. Las vistas declaran interés
 * con `retain`; el directorio los consulta a Messaging en lotes y vuelve a consultar a uno
 * cuando llega su `presence-refresh` (el aviso es una invalidación, no trae el estado). Al
 * conectarse o reconectarse el socket vuelve a pedir todos, porque los avisos no tienen replay.
 * Si una consulta falla, se conserva lo último conocido hasta el próximo aviso o reconexión.
 */
export class PresenceDirectory {
  readonly statuses = signal<ReadonlyMap<string, PresenceStatus>>(new Map());
  private readonly interest = new Map<string, number>();
  private readonly pending = new Set<string>();
  private readonly subscriptions = new Subscription();
  private timer: ReturnType<typeof setTimeout> | null = null;
  private disposed = false;

  constructor(
    source: RealtimeEventSource,
    private readonly query: QueryPresence,
    private readonly batchDelayMs = 50,
  ) {
    this.subscriptions.add(
      source.frames$.subscribe(frame => {
        const notice = refreshSchema.safeParse(frame);
        if (!notice.success) return;
        const username = normalize(notice.data.username);
        if (this.interest.has(username)) this.schedule([username]);
      }),
    );
    this.subscriptions.add(
      source.connectionState$.subscribe(({status}) => {
        if (status === 'ready') this.schedule([...this.interest.keys()]);
      }),
    );
  }

  /** Mantiene el interés en estos usuarios hasta llamar a la función devuelta. */
  retain(usernames: readonly string[]): () => void {
    const names = [...new Set(usernames.map(normalize).filter(Boolean))];
    const added = names.filter(name => !this.interest.has(name));
    for (const name of names) {
      this.interest.set(name, (this.interest.get(name) ?? 0) + 1);
    }
    if (added.length > 0) this.schedule(added);
    let released = false;
    return () => {
      if (released) return;
      released = true;
      for (const name of names) {
        const count = (this.interest.get(name) ?? 1) - 1;
        if (count > 0) this.interest.set(name, count);
        else this.interest.delete(name);
      }
    };
  }

  dispose(): void {
    this.disposed = true;
    this.subscriptions.unsubscribe();
    if (this.timer) clearTimeout(this.timer);
    this.timer = null;
    this.pending.clear();
  }

  private schedule(usernames: readonly string[]): void {
    if (this.disposed || usernames.length === 0) return;
    for (const name of usernames) this.pending.add(name);
    this.timer ??= setTimeout(() => void this.flush(), this.batchDelayMs);
  }

  private async flush(): Promise<void> {
    this.timer = null;
    const batch = [...this.pending].filter(name => this.interest.has(name));
    this.pending.clear();
    for (let start = 0; start < batch.length; start += PRESENCE_QUERY_LIMIT) {
      const chunk = batch.slice(start, start + PRESENCE_QUERY_LIMIT);
      let result: Record<string, PresenceStatus>;
      try {
        result = await this.query(chunk);
      } catch {
        continue;
      }
      if (this.disposed) return;
      const next = new Map(this.statuses.value);
      for (const [username, status] of Object.entries(result)) {
        next.set(normalize(username), status);
      }
      this.statuses.value = next;
    }
  }
}
