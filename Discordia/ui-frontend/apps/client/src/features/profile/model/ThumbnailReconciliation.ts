import {Subscription} from 'rxjs';

import type {
  RealtimeCommandDispatcher,
  RealtimeCommandScheduler,
} from '../../../shared/realtime/model/RealtimeCommand';
import {
  thumbnailKeyPrefix,
  thumbnailReconcileType,
} from './ThumbnailRefreshCommand';

export const THUMBNAIL_RECONCILE_PERIOD_MS = 3 * 60 * 60 * 1_000;

type Interest = {references: number; dueAt: number; pending: boolean};

export class ThumbnailReconciliation {
  private readonly interests = new Map<string, Interest>();
  private readonly subscriptions = new Subscription();
  private cancelTimer?: () => void;
  private readonly firstRefreshes = new Set<string>();
  private readonly owner?: string;
  private active = false;
  private disposed = false;

  constructor(
    private readonly commands: RealtimeCommandDispatcher,
    private readonly scheduler: RealtimeCommandScheduler,
    private readonly options: {
      owner?: string;
      refreshOnFirstRetain?: boolean;
    } = {},
  ) {
    this.owner = options.owner?.toLowerCase();
    this.subscriptions.add(
      commands.results$.subscribe(result => {
        if (!result.key.startsWith(thumbnailKeyPrefix)) return;
        const interest = this.interests.get(
          result.key.slice(thumbnailKeyPrefix.length),
        );
        if (!interest || (result.status !== 'success' && !interest.pending))
          return;
        interest.pending = false;
        interest.dueAt = this.scheduler.now() + THUMBNAIL_RECONCILE_PERIOD_MS;
        this.schedule();
      }),
    );
  }

  retain(usernames: readonly string[]): () => void {
    if (this.disposed) return () => undefined;
    const keys = [...new Set(usernames.map(name => name.toLowerCase()))].filter(
      name => name !== this.owner && /^[a-z0-9._-]{3,22}$/.test(name),
    );
    for (const key of keys) {
      const interest = this.interests.get(key);
      if (interest) interest.references += 1;
      else {
        const immediate =
          this.options.refreshOnFirstRetain && !this.firstRefreshes.has(key);
        this.interests.set(key, {
          references: 1,
          dueAt:
            this.scheduler.now() +
            (immediate ? 0 : THUMBNAIL_RECONCILE_PERIOD_MS),
          pending: false,
        });
      }
    }
    this.schedule();

    let released = false;
    return () => {
      if (released) return;
      released = true;
      for (const key of keys) {
        const interest = this.interests.get(key);
        if (interest && --interest.references === 0) this.interests.delete(key);
      }
      this.schedule();
    };
  }

  setActive(active: boolean): void {
    if (this.disposed || active === this.active) return;
    this.active = active;
    if (active) this.reconcile();
    else this.schedule();
  }

  dispose(): void {
    this.disposed = true;
    this.active = false;
    this.schedule();
    this.subscriptions.unsubscribe();
    this.interests.clear();
    this.firstRefreshes.clear();
  }

  private reconcile(): void {
    if (!this.active) return;
    const now = this.scheduler.now();

    for (const [username, interest] of this.interests) {
      if (interest.pending || interest.dueAt > now) continue;
      const initial =
        this.options.refreshOnFirstRetain === true &&
        !this.firstRefreshes.has(username);
      if (initial) this.firstRefreshes.add(username);
      interest.pending = true;
      if (
        !this.commands.dispatch({
          origin: 'timer',
          payload: {type: thumbnailReconcileType, username, initial},
        })
      ) {
        interest.pending = false;
        interest.dueAt = now + THUMBNAIL_RECONCILE_PERIOD_MS;
      }
    }
    this.schedule();
  }

  private schedule(): void {
    this.cancelTimer?.();
    this.cancelTimer = undefined;
    if (!this.active) return;
    let next = Infinity;
    for (const interest of this.interests.values()) {
      if (!interest.pending) next = Math.min(next, interest.dueAt);
    }
    if (Number.isFinite(next)) {
      this.cancelTimer = this.scheduler.schedule(
        () => {
          this.cancelTimer = undefined;
          this.reconcile();
        },
        Math.max(0, next - this.scheduler.now()),
      );
    }
  }
}
